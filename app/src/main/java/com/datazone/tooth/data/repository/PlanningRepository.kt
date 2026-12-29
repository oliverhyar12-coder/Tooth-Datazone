package com.datazone.tooth.data.repository

import androidx.room.withTransaction
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.finance.Tender
import java.time.LocalDate
import kotlinx.coroutines.flow.*

data class PlannedSite(
    val fdi: Int, val procedure: Condition = Condition.FILLING, val estimate: String = "",
    val description: String = "", val faces: Set<Face> = emptySet(),
)
data class TreatmentGroup(val id: Long, val courses: List<Course>) {
    val completed get() = courses.count { it.current.step.stage == Stage.COMPLETED }
    val active get() = courses.filter { it.current.step.stage != Stage.CANCELLED }
}
data class QuoteLine(val fdi: Int, val procedure: String, val amount: Long)
data class Estimate(val clinic: Clinic, val patient: Long, val name: String, val group: Long,
    val effective: LocalDate, val currency: Tender, val lines: List<QuoteLine>) {
    val total = lines.fold(0L) { total, line -> Math.addExact(total, line.amount) }
}

class PlanningRepository(private val db: ToothDatabase, private val clinical: ClinicalRepository) {
    private val work = db.work()
    fun billable(patient: Long, performed: Long) = work.billable(patient, performed)
    fun due(day: LocalDate) = work.due(day.toString())
    fun currentRecall(patient: Long, id: Long) = work.observePending(patient, id)
    fun recalls(patient: Long, limit: Int) = work.history(patient, limit)

    private suspend fun active(patient: Long) =
        requireNotNull(db.patients().snapshot(patient)?.takeUnless { it.archived }) { "Reopen an active patient." }

    suspend fun recall(patient: Long, reason: RecallReason, due: String, notes: String,
        previous: Long? = null, state: RecallState = RecallState.OPEN) = db.withTransaction {
        active(patient)
        val prior = previous?.let {
            requireNotNull(work.pending(patient, it)) { "Recall changed. Reopen the patient." }
        }
        require(prior == null || prior.reasonType == reason)
        require(notes.length <= 2000 && notes.safeText(true)) { "Use up to 2,000 characters." }
        require(due.length == 10 && LocalDate.parse(due).year in 1..9999) { "Check the due date." }
        if (state != RecallState.OPEN) require(prior != null && prior.due == due)
        val row = Recall(patientId = patient, reasonType = reason, due = due, notes = notes.trim(),
            recallState = state, previousId = previous)
        val id = work.append(row)
        db.care().audit(RecordEvent(patientId = patient, action = "Recall #$id · $state", detail = "${reason.label} · $due"))
        id
    }

    fun groups(patient: Long) = combine(work.memberships(patient), clinical.courses(patient)) { members, courses ->
        val roots = courses.associateBy { it.id }
        members.groupBy { it.groupId }.mapNotNull { (group, links) ->
            val items = links.mapNotNull { roots[it.planId] }
            if (items.size == links.size) TreatmentGroup(group, items) else null
        }
    }

    suspend fun create(exam: Exam, sites: List<PlannedSite>, currency: Tender, start: String?) = db.withTransaction {
        active(exam.patientId)
        require(db.dental().exam(exam.patientId, exam.id)?.version == exam.version) { "Reopen the current exam." }
        require(sites.map { it.fdi }.distinct().size >= 2) { "Choose at least two teeth." }
        require(sites.distinctBy { Triple(it.fdi, it.procedure, it.faces) }.size == sites.size) {
            "Check repeated procedures on the same tooth and surfaces."
        }
        if (start != null) require(start.length == 10 && LocalDate.parse(start) >= exam.date) {
            "Choose a start on or after the exam."
        }
        val care = CareRepository(db)
        val ids = sites.map { site ->
            require(site.description.length <= 2000 && site.description.safeText(true)) { "Check procedure descriptions." }
            val amount = site.estimate.takeUnless(String::isBlank)?.let(currency::parse)
            val id = care.plan(exam.patientId, exam.id, site.fdi, site.procedure, site.faces, site.description)
            db.clinical().insert(PlanDetail(planId = id, priority = Priority.ROUTINE,
                description = site.description.trim(), currency = currency, estimate = amount, actual = null,
                starts = start, expected = null))
            id
        }
        val group = ids.first()
        work.link(ids.map { PlanMember(it, group) })
        db.care().audit(RecordEvent(patientId = exam.patientId, action = "Treatment plan #$group",
            detail = sites.joinToString { "FDI ${it.fdi} · ${it.procedure.label}" }))
        group
    }

    suspend fun estimate(patient: Long, group: Long) = db.withTransaction {
        val person = active(patient)
        val plan = requireNotNull(groups(patient).first().find { it.id == group })
        val details = plan.active.map { course -> course to requireNotNull(clinical.detail(course.id).first()) }
        val currency = requireNotNull(details.map { it.second.currency }.distinct().singleOrNull()) {
            "Use one currency across all active procedures."
        }
        val lines = details.map { (course, detail) ->
            val item = course.current
            val label = listOf(item.step.code.labelFor(RecordType.COMPLETED), item.step.faces, detail.description)
                .filter { it.isNotBlank() }.joinToString(" · ")
            QuoteLine(item.fdi, label, requireNotNull(detail.estimate) { "Enter each estimated cost first." })
        }
        Estimate(checkNotNull(db.clinic().clinic().first()).profile, patient, person.name, group,
            LocalDate.now(), currency, lines)
    }
}
