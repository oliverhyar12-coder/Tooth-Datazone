package com.datazone.tooth.domain.chart

/** FDI numbers are always interpreted from the patient's perspective. */
enum class Dentition(val label: String) {
    PERMANENT("Permanent"), PRIMARY("Primary"), MIXED("Mixed");

    fun contains(fdi: Int): Boolean = Tooth.from(fdi)?.let {
        when (this) {
            PERMANENT -> !it.primary
            PRIMARY -> it.primary
            MIXED -> true
        }
    } == true

    val teeth: List<Tooth> get() = Tooth.all.filter { contains(it.fdi) }
}

enum class Face(val label: String) {
    M("Mesial"), D("Distal"), B("Buccal"), L("Lingual"), P("Palatal"), O("Occlusal"), I("Incisal");

    // Use the requested seven codes. B is the facial surface, labial on anterior teeth.
    fun labelFor(tooth: Tooth) = if (this == B && tooth.anterior) "Labial" else label
}

enum class ToothKind(val label: String) {
    CENTRAL("central incisor"), LATERAL("lateral incisor"), CANINE("canine"),
    FIRST_PREMOLAR("first premolar"), SECOND_PREMOLAR("second premolar"),
    FIRST_MOLAR("first molar"), SECOND_MOLAR("second molar"), THIRD_MOLAR("third molar")
}

class Tooth private constructor(val fdi: Int) {
    val quadrant = fdi / 10
    val position = fdi % 10
    val primary = quadrant > 4
    val upper = quadrant in setOf(1, 2, 5, 6)
    val right = quadrant in setOf(1, 4, 5, 8)
    val anterior = position <= 3
    val molar = position >= if (primary) 4 else 6
    val kind = when (position) {
        1 -> ToothKind.CENTRAL
        2 -> ToothKind.LATERAL
        3 -> ToothKind.CANINE
        4 -> if (primary) ToothKind.FIRST_MOLAR else ToothKind.FIRST_PREMOLAR
        5 -> if (primary) ToothKind.SECOND_MOLAR else ToothKind.SECOND_PREMOLAR
        6 -> ToothKind.FIRST_MOLAR
        7 -> ToothKind.SECOND_MOLAR
        else -> ToothKind.THIRD_MOLAR
    }
    val name = (if (upper) "Upper " else "Lower ") + (if (right) "right " else "left ") +
        (if (primary) "primary " else "") + kind.label
    val inner = if (upper) Face.P else Face.L
    val edge = if (anterior) Face.I else Face.O
    val faces = listOf(Face.M, Face.D, Face.B, inner, edge)

    companion object {
        val all = (1..8).flatMap { quadrant ->
            (1..(if (quadrant <= 4) 8 else 5)).map { Tooth(quadrant * 10 + it) }
        }
        private val byId = all.associateBy { it.fdi }
        fun from(fdi: Int): Tooth? = byId[fdi]
        fun require(fdi: Int): Tooth = requireNotNull(from(fdi)) { "Invalid FDI identifier" }
    }
}

data class Selection(val ids: Set<Int> = emptySet(), val multiple: Boolean = false) {
    val focused get() = ids.lastOrNull()

    fun tap(fdi: Int, dentition: Dentition): Selection {
        require(dentition.contains(fdi))
        val next = when {
            !multiple -> setOf(fdi)
            fdi in ids -> ids - fdi
            else -> ids + fdi
        }
        return copy(ids = next)
    }

    fun toggleMultiple(): Selection = if (multiple) {
        Selection(ids.takeLastOne())
    } else copy(multiple = true)

    private fun Set<Int>.takeLastOne() = lastOrNull()?.let { setOf(it) }.orEmpty()

    val commonFaces: List<Face> get() = focused?.let { last ->
        Tooth.require(last).faces.filter { face -> ids.all { face in Tooth.require(it).faces } }
    }.orEmpty()
}
