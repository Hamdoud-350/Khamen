package com.naoufel.guesstheplayer.engine

import java.text.Normalizer

/**
 * سؤال نعم/لا يمكن طرحه عن بطاقة لاعب.
 *
 * الأنواع المنظمة تُبنى من واجهة منشئ الأسئلة، ويمكن تقييمها آليًا عبر
 * [matches] (مفيد للتحقق ولخطوة الذكاء الاصطناعي لاحقًا)، لكن في اللعب
 * على هاتف واحد يجيب صاحب البطاقة بنفسه: نعم أو لا أو لست متأكدًا.
 * أما [FreeText] فهو سؤال حر لا يمكن تقييمه آليًا.
 */
sealed interface GameQuestion {
    /** نص السؤال بالعربية كما يظهر للاعبين. */
    val textAr: String

    /**
     * هل تنطبق صفة السؤال على [footballer]؟
     * تعيد null للأسئلة الحرة التي لا تقييم آليًا لها.
     */
    fun matches(footballer: Footballer, currentYear: Int): Boolean?

    data class Nationality(val value: String) : GameQuestion {
        override val textAr: String get() = "هل جنسيته $value؟"
        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            sameText(footballer.nationality, value)
    }

    data class Continent(val value: String) : GameQuestion {
        override val textAr: String get() = "هل هو من قارة $value؟"
        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            sameText(footballer.continent, value)
    }

    data class PositionIs(val position: Position) : GameQuestion {
        override val textAr: String get() = "هل مركزه ${position.labelAr}؟"
        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            footballer.position == position
    }

    data class CurrentClub(val value: String) : GameQuestion {
        override val textAr: String get() = "هل يلعب حاليًا في $value؟"
        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            footballer.currentClub?.let { sameText(it, value) } == true
    }

    data class FormerClub(val value: String) : GameQuestion {
        override val textAr: String get() = "هل لعب سابقًا في $value؟"
        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            footballer.formerClubs.any { sameText(it, value) }
    }

    data class League(val value: String) : GameQuestion {
        override val textAr: String get() = "هل لعب في $value؟"
        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            footballer.leagues.any { sameText(it, value) }
    }

    data class AgeRange(val minAge: Int, val maxAge: Int) : GameQuestion {
        init {
            require(minAge in 0..120 && maxAge in minAge..120) {
                "نطاق العمر غير صالح: $minAge إلى $maxAge"
            }
        }

        override val textAr: String get() = "هل عمره بين $minAge و$maxAge سنة؟"
        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            footballer.approximateAge(currentYear) in minAge..maxAge
    }

    data class FootIs(val foot: Foot) : GameQuestion {
        override val textAr: String
            get() = when (foot) {
                Foot.LEFT -> "هل قدمه المفضلة هي اليسرى؟"
                Foot.RIGHT -> "هل قدمه المفضلة هي اليمنى؟"
                Foot.BOTH -> "هل يجيد اللعب بكلتا قدميه؟"
                Foot.UNKNOWN -> "هل قدمه المفضلة معروفة؟"
            }

        override fun matches(footballer: Footballer, currentYear: Int): Boolean? =
            if (footballer.foot == Foot.UNKNOWN) null else footballer.foot == foot
    }

    data class Trophy(val value: String) : GameQuestion {
        override val textAr: String get() = "هل فاز بـ$value؟"
        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            footballer.trophies.any { sameText(it, value) }
    }

    data class Retired(val value: Boolean) : GameQuestion {
        override val textAr: String
            get() = if (value) "هل اعتزل اللعب؟" else "هل ما زال يلعب حاليًا؟"

        override fun matches(footballer: Footballer, currentYear: Int): Boolean =
            footballer.retired == value
    }

    data class FreeText(val text: String) : GameQuestion {
        init {
            require(text.isNotBlank()) { "نص السؤال الحر لا يمكن أن يكون فارغًا" }
        }

        override val textAr: String get() = text.trim()
        override fun matches(footballer: Footballer, currentYear: Int): Boolean? = null
    }
}

/** مقارنة نصية متسامحة: تتجاهل حالة الأحرف والتشكيل وعلامات الترقيم الزائدة. */
internal fun sameText(a: String, b: String): Boolean = normalize(a) == normalize(b)

/** تطبيع نص للبحث والمقارنة بالعربية والإنجليزية. */
fun normalizeForSearch(text: String): String = normalize(text)

private fun normalize(text: String): String {
    val decomposed = Normalizer.normalize(text.lowercase().trim(), Normalizer.Form.NFD)
    return decomposed
        .replace(Regex("\\p{Mn}+"), "") // علامات التشكيل اللاتينية والعربية
        .replace('أ', 'ا')
        .replace('إ', 'ا')
        .replace('آ', 'ا')
        .replace('ة', 'ه')
        .replace('ى', 'ي')
        .replace(Regex("\\s+"), " ")
        .trim()
}
