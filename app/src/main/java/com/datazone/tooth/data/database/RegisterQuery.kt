package com.datazone.tooth.data.database

import androidx.sqlite.db.SimpleSQLiteQuery
import com.datazone.tooth.domain.*
import java.time.LocalDate

/** Only fixed SQL fragments are composed. Every search value and page boundary is bound. */
internal fun registerPage(query: PatientQuery, today: LocalDate): SimpleSQLiteQuery = with(query) {
    require(limit in 1..501 && text.length <= 254)
    val args = mutableListOf<Any>(if (archived) 1 else 0)
    val sql = StringBuilder(SUMMARY).append("WHERE archived=?")
    fun constraint(predicate: String, vararg parameters: Any) {
        sql.append(" AND ").append(predicate)
        args.addAll(parameters)
    }
    val term = text.nameKey()
    val canonicalId = term.removePrefix("td-").toLongOrNull()?.takeIf { it > 0 && patientNumber(it).searchKey() == term }
    if (canonicalId != null) constraint("id=?", canonicalId)
    else if (term.isNotEmpty()) {
        val search = mutableListOf("instr(nameKey,?)>0", "instr(emailKey,?)>0")
        val values = mutableListOf(term, term)
        // A lone letter such as "d" must not match the common TD- prefix of every ID.
        if (term.any { it in '0'..'9' } && term.all { it in "td-0123456789" }) {
            search.add("instr(printf('td-%06d',id),?)>0")
            values.add(term)
        }
        if (term.all { it in "+0123456789(). -" } && term.digits().isNotEmpty()) {
            search.add("instr(phoneDigits,?)>0")
            values.add(term.digits())
        }
        constraint(search.joinToString(" OR ", "(", ")"), *values.toTypedArray())
    }
    filters.gender?.let { constraint("gender=?", it.name) }
    if (filters.alerts) constraint("alerts!=''")
    if (filters.allergy) constraint("allergies!=''")
    if (filters.children) constraint("birthDate>?", today.minusYears(18).toString())
    if (filters.thisMonth) constraint("registered BETWEEN ? AND ?", today.withDayOfMonth(1).toString(), today.toString())
    if (filters.openPlans) constraint("""EXISTS (SELECT 1 FROM dental_exams x
        CROSS JOIN exam_teeth t ON x.id=t.examId CROSS JOIN treatment_steps s ON s.toothId=t.id
        WHERE x.patientId=patients.id AND s.stage IN ('PLANNED','SCHEDULED','HOLD','ONGOING')
        AND NOT EXISTS (SELECT 1 FROM treatment_steps n WHERE n.previousId=s.id))""")

    val key = when (order) {
        SortOrder.NAME -> "nameKey"
        SortOrder.UPDATED -> "modifiedAt"
        else -> "registered"
    }
    val ascending = order == SortOrder.OLDEST || order == SortOrder.NAME
    val direction = if (ascending) "ASC" else "DESC"
    after?.let { boundary ->
        val compare = if (ascending) ">" else "<"
        val value: Any = if (order == SortOrder.UPDATED) boundary.key.toLong() else boundary.key
        constraint("($key,id) $compare (?,?)", value, boundary.id)
    }
    sql.append(" ORDER BY $key $direction,id $direction LIMIT ?")
    args.add(limit)
    SimpleSQLiteQuery(sql.toString(), args.toTypedArray())
}
