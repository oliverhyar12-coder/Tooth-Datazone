package com.datazone.tooth.domain.chart

import com.datazone.tooth.domain.safeText

/** Negative IDs exist only in the editor. One undo step can cover several selected teeth. */
class ChartDraft private constructor(
    val base: Chart,
    val pending: List<Revision>,
    private val nextId: Long,
) {
    constructor(chart: Chart) : this(chart, emptyList(), -1)

    val shown = Chart(base.exam, base.revisions + pending)
    val changes get() = pending.map { it.change }

    fun add(teeth: Set<Int>, finding: Finding): ChartDraft {
        if (teeth.isEmpty()) throw InvalidChart("Select a tooth first.")
        val additions = teeth.mapIndexed { index, fdi ->
            Revision(nextId - index, Change(fdi, finding), 0)
        }
        return updated(pending + additions, nextId - additions.size)
    }

    fun revise(id: Long, kind: ChangeKind, finding: Finding?, reason: String): ChartDraft {
        val original = shown.current.singleOrNull { it.id == id } ?: throw ChartConflict()
        if (id < 0) {
            if (kind == ChangeKind.INVALIDATE) return updated(pending - original, nextId)
            val revised = original.copy(change = original.change.copy(finding = finding))
            return updated(pending.map { if (it.id == id) revised else it }, nextId)
        }
        val change = Change(original.fdi, finding, kind, original.id, reason.trim())
        return updated(pending + Revision(nextId, change, 0), nextId - 1)
    }

    private fun updated(entries: List<Revision>, next: Long): ChartDraft {
        validateChanges(base, entries.map { it.change })
        return ChartDraft(base, entries, next)
    }
}

private fun validateFinding(tooth: Tooth, finding: Finding) {
    val condition = finding.condition
    val issue = when {
        !finding.notes.safeText(true) -> "Remove control characters from the notes."
        finding.notes.length > 4000 -> "Use up to 4,000 characters for clinical notes."
        condition == Condition.OTHER && finding.notes.isBlank() -> "Describe the other finding in clinical notes."
        finding.type == RecordType.COMPLETED && !condition.canRecordProcedure ->
            "This condition can only be recorded as an observation."
        finding.faces.isNotEmpty() && !condition.supportsFaces -> "This condition applies to the whole tooth."
        !tooth.faces.containsAll(finding.faces) -> "Check the surfaces for FDI ${tooth.fdi}."
        else -> null
    }
    if (issue != null) throw InvalidChart(issue)
}

private fun incompatible(a: Finding, b: Finding): Boolean {
    if (a.condition == b.condition) {
        if (a.condition == Condition.OTHER && a.notes.trim() != b.notes.trim()) return false
        return a.faces.isEmpty() || b.faces.isEmpty() || a.faces.any { it in b.faces }
    }
    val pair = setOf(a.condition, b.condition)
    if (a.condition.axis != null && a.condition.axis == b.condition.axis) return true
    if (pair.any { it.axis != null } && Condition.RETAINED_ROOT in pair) return true
    if (Condition.HEALTHY in pair) return true
    if (Condition.OTHER in pair) return false
    // A missing natural tooth can have a replacement at that site.
    if (Condition.MISSING in pair || Condition.EXTRACTED in pair) {
        return Condition.IMPLANT !in pair && Condition.BRIDGE !in pair
    }
    if (Condition.IMPLANT in pair) {
        return Condition.CROWN !in pair && Condition.BRIDGE !in pair && Condition.MOBILITY !in pair
    }
    return false
}

/** The repository repeats these checks on the actual, patient-scoped snapshot under a write lock. */
fun validateChanges(base: Chart, changes: List<Change>) {
    val existing = base.current.associateBy { it.id }
    val replaced = mutableSetOf<Long>()
    for (change in changes) {
        if (!base.exam.dentition.contains(change.fdi)) throw InvalidChart("Check the FDI number and dentition.")
        if ((change.kind == ChangeKind.ADD) != (change.previousId == null) ||
            (change.kind == ChangeKind.INVALIDATE) != (change.finding == null)
        ) throw InvalidChart("Invalid revision.")
        change.previousId?.let { previous ->
            val old = existing[previous] ?: throw ChartConflict()
            if (old.fdi != change.fdi || !replaced.add(previous)) throw ChartConflict()
            if (old.finding == change.finding) throw InvalidChart("Make a change before applying this revision.")
        }
        if (!change.reason.safeText(true)) throw InvalidChart("Remove control characters from the reason.")
        if (change.reason.length > 500) throw InvalidChart("Use up to 500 characters for the reason.")
        if (change.kind in setOf(ChangeKind.CORRECT, ChangeKind.INVALIDATE) && change.reason.isBlank()) {
            throw InvalidChart("Record a reason for this change.")
        }
        change.finding?.let { validateFinding(Tooth.require(change.fdi), it) }
    }
    val remaining = base.current.filter { it.id !in replaced }.map { it.change }
    val byTooth = (remaining + changes).filter { it.finding != null }.groupBy { it.fdi }
    for ((fdi, entries) in byTooth) {
        val findings = entries.mapNotNull { it.finding }
        findings.forEachIndexed { i, finding ->
            if (findings.take(i).any { incompatible(it, finding) }) {
                throw InvalidChart("FDI $fdi has a duplicate or incompatible finding. Review this tooth first.")
            }
        }
    }
}
