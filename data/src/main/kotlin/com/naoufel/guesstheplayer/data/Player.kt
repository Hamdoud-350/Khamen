package com.naoufel.guesstheplayer.data

import com.naoufel.guesstheplayer.engine.Foot
import com.naoufel.guesstheplayer.engine.Footballer
import com.naoufel.guesstheplayer.engine.Position
import kotlinx.serialization.Serializable

/**
 * نموذج لاعب كما هو محفوظ في ملف players.json.
 *
 * - [position]: واحدة من GK أو DF أو MF أو FW (وتقبل DEF أو MID أو FWD أيضًا).
 * - [foot]: واحدة من left أو right أو both، أو فارغة عند عدم التأكد.
 * - أول نادٍ في [clubs] هو النادي الحالي (أو الأخير للمعتزل)، والبقية أندية سابقة.
 * - [verify] تعني أن معلومة متغيرة (كالنادي الحالي) تحتاج إلى تحقق قبل اعتماد
 *   مجموعة البيانات النهائية.
 */
@Serializable
data class Player(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val aliases: List<String> = emptyList(),
    val nationality: String,
    val continent: String = "",
    val currentClub: String? = null,
    val position: String,
    val clubs: List<String> = emptyList(),
    val leagues: List<String> = emptyList(),
    val birthYear: Int,
    val foot: String? = null,
    val trophies: List<String> = emptyList(),
    val retired: Boolean = false,
    val verify: Boolean = false,
) {
    /** يحوّل نموذج البيانات إلى بطاقة محرك اللعبة. */
    fun toFootballer(): Footballer = Footballer(
        id = id,
        nameAr = nameAr,
        nameEn = nameEn,
        aliases = aliases,
        nationality = nationality,
        continent = continent,
        position = when (position.uppercase()) {
            "GK" -> Position.GOALKEEPER
            "DF", "DEF" -> Position.DEFENDER
            "MF", "MID" -> Position.MIDFIELDER
            "FW", "FWD" -> Position.FORWARD
            else -> throw IllegalArgumentException("مركز غير معروف للاعب $id: $position")
        },
        clubs = clubs,
        leagues = leagues,
        birthYear = birthYear,
        foot = when (foot?.uppercase()) {
            "LEFT" -> Foot.LEFT
            "RIGHT" -> Foot.RIGHT
            "BOTH" -> Foot.BOTH
            null -> Foot.UNKNOWN
            else -> throw IllegalArgumentException("قدم غير معروفة للاعب $id: $foot")
        },
        trophies = trophies,
        retired = retired,
    )
}
