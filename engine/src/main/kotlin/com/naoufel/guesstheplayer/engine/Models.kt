package com.naoufel.guesstheplayer.engine

/** مركز اللاعب الأساسي. */
enum class Position(val labelAr: String) {
    GOALKEEPER("حارس مرمى"),
    DEFENDER("مدافع"),
    MIDFIELDER("لاعب وسط"),
    FORWARD("مهاجم"),
}

/** القدم المفضلة. */
enum class Foot(val labelAr: String) {
    LEFT("اليسرى"),
    RIGHT("اليمنى"),
    BOTH("كلتاهما"),

    /** غير مؤكدة في البيانات؛ لا تُخترع لها قيمة. */
    UNKNOWN("غير مؤكدة"),
}

/**
 * بطاقة لاعب كرة قدم سرية.
 *
 * اتفاقية البيانات: أول نادٍ في [clubs] هو النادي الحالي (أو الأخير للمعتزل)،
 * وبقية الأندية هي أندية سابقة.
 */
data class Footballer(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val aliases: List<String> = emptyList(),
    val nationality: String,
    val continent: String,
    val position: Position,
    val clubs: List<String> = emptyList(),
    val leagues: List<String> = emptyList(),
    val birthYear: Int,
    val foot: Foot,
    val trophies: List<String> = emptyList(),
    val retired: Boolean = false,
) {
    val currentClub: String? get() = clubs.firstOrNull()
    val formerClubs: List<String> get() = clubs.drop(1)

    /** العمر التقريبي في سنة معينة (من دون معرفة يوم الميلاد). */
    fun approximateAge(currentYear: Int): Int = currentYear - birthYear

    /** كل الأسماء التي يمكن البحث بها عن هذا اللاعب. */
    val searchableNames: List<String> get() = listOf(nameAr, nameEn) + aliases
}

/** إجابة صاحب البطاقة عن سؤال نعم/لا. */
enum class Answer(val labelAr: String) {
    YES("نعم"),
    NO("لا"),
    NOT_SURE("لست متأكدًا"),
}

/** مرحلة الدور الحالي. */
enum class TurnStage {
    /** اللاعب الحالي يختار هدفًا وسؤالًا، ويمكنه التخمين قبل السؤال. */
    ASKING,

    /** طُرح السؤال وننتظر إجابة صاحب البطاقة. */
    AWAITING_ANSWER,

    /** أُجيب عن السؤال؛ يمكن للسائل التخمين ثم إنهاء دوره. */
    AFTER_ANSWER,
}

enum class GamePhase {
    IN_PROGRESS,
    ROUND_FINISHED,
}

/**
 * مشارك في الجولة.
 *
 * [score] مجموع النقاط عبر الجولات، و[roundScore] نقاط الجولة الحالية فقط.
 * عند كشف البطاقة تخرج البطاقة من الجولة، لكن اللاعب يستمر في السؤال والتخمين
 * ما دامت لديه محاولات، حتى يمكن كشف آخر بطاقة متبقية.
 */
data class Participant(
    val id: Int,
    val name: String,
    val card: Footballer,
    val cardRevealed: Boolean = false,
    val attemptsLeft: Int = MAX_GUESS_ATTEMPTS,
    val score: Int = 0,
    val roundScore: Int = 0,
) {
    companion object {
        const val MAX_GUESS_ATTEMPTS: Int = 3
    }
}

/** سؤال مسجل في سجل الجولة. تكون [answer] فارغة حتى يجيب صاحب البطاقة. */
data class QuestionRecord(
    val sequence: Int,
    val askerId: Int,
    val targetId: Int,
    val question: GameQuestion,
    val answer: Answer? = null,
)

/** محاولة تخمين مسجلة في سجل الجولة. */
data class GuessRecord(
    val sequence: Int,
    val guesserId: Int,
    val targetId: Int,
    val guessedFootballerId: String,
    val guessedName: String,
    val correct: Boolean,
    val attemptsLeftAfter: Int,
    val pointsAwarded: Int,
)

/** نتيجة محاولة تخمين واحدة. */
data class GuessOutcome(
    val record: GuessRecord,
    val roundFinished: Boolean,
)

/** حالة اللعبة الكاملة وغير القابلة للتعديل مباشرة. */
data class GameState(
    val players: List<Participant>,
    val currentTurnIndex: Int,
    val stage: TurnStage = TurnStage.ASKING,
    val phase: GamePhase = GamePhase.IN_PROGRESS,
    val questions: List<QuestionRecord> = emptyList(),
    val guesses: List<GuessRecord> = emptyList(),
    val roundNumber: Int = 1,
) {
    val currentPlayer: Participant get() = players[currentTurnIndex]

    val pendingQuestion: QuestionRecord?
        get() = questions.lastOrNull()?.takeIf { it.answer == null }

    fun playerById(id: Int): Participant =
        players.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("لا يوجد لاعب بالمعرّف $id")

    /** الأهداف الصالحة للسؤال أو التخمين من لاعب معين: بطاقات غير مكشوفة لغيره. */
    fun validTargetsFor(playerId: Int): List<Participant> =
        players.filter { it.id != playerId && !it.cardRevealed }

    val allCardsRevealed: Boolean get() = players.all { it.cardRevealed }

    /**
     * هل يستطيع أي لاعب تخمين بطاقة متبقية؟ إذا لم يستطع أحد، تنتهي الجولة
     * بدل أن تتوقف؛ ويشمل ذلك حالة نفاد محاولات الجميع.
     */
    val someoneCanStillGuess: Boolean
        get() = players.any { it.attemptsLeft > 0 && validTargetsFor(it.id).isNotEmpty() }
}
