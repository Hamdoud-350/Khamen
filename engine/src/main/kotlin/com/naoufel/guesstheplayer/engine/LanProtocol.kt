package com.naoufel.guesstheplayer.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.random.Random

/**
 * بروتوكول اللعب عبر الشبكة المحلية (LAN).
 *
 * النموذج: المضيف هو المرجع الوحيد (host-authoritative). يحتفظ هاتف المضيف
 * بمحرك اللعبة الكامل داخل [LanRoom]، ويرسل لكل لاعب لقطة مخصصة
 * [LanSnapshot] لا تحتوي بطاقة أي لاعب آخر ما دامت سرية. العملاء يرسلون
 * أفعالًا فقط (سؤال/إجابة/تخمين...)، والمضيف يتحقق منها عبر المحرك نفسه
 * المستعمل في اللعب على هاتف واحد، فلا يمكن لعميل معدّل تجاوز القواعد.
 *
 * النقل: سطر JSON واحد لكل رسالة عبر TCP. الاكتشاف عبر بث UDP، مع إدخال
 * عنوان IP يدويًا لحالة نقطة الاتصال (hotspot) إن لم يصل البث.
 */

/** مراحل غرفة الشبكة المحلية كما يراها العملاء. */
enum class LanPhase { LOBBY, IN_GAME, ROUND_FINISHED }

/** بطاقة لاعب كرة قدم بصيغة قابلة للإرسال عبر الشبكة. */
@Serializable
data class FootballerDto(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val aliases: List<String> = emptyList(),
    val nationality: String,
    val continent: String,
    val position: String,
    val clubs: List<String> = emptyList(),
    val leagues: List<String> = emptyList(),
    val birthYear: Int,
    val foot: String,
    val trophies: List<String> = emptyList(),
    val retired: Boolean = false,
) {
    fun toFootballer(): Footballer = Footballer(
        id = id,
        nameAr = nameAr,
        nameEn = nameEn,
        aliases = aliases,
        nationality = nationality,
        continent = continent,
        position = Position.valueOf(position),
        clubs = clubs,
        leagues = leagues,
        birthYear = birthYear,
        foot = Foot.valueOf(foot),
        trophies = trophies,
        retired = retired,
    )

    companion object {
        fun from(footballer: Footballer): FootballerDto = FootballerDto(
            id = footballer.id,
            nameAr = footballer.nameAr,
            nameEn = footballer.nameEn,
            aliases = footballer.aliases,
            nationality = footballer.nationality,
            continent = footballer.continent,
            position = footballer.position.name,
            clubs = footballer.clubs,
            leagues = footballer.leagues,
            birthYear = footballer.birthYear,
            foot = footballer.foot.name,
            trophies = footballer.trophies,
            retired = footballer.retired,
        )
    }
}

/**
 * لاعب كما يظهر في لقطة مخصصة لمستلم معين.
 * [card] لا تُملأ إلا إذا كانت بطاقة المستلم نفسه، أو كُشفت البطاقة،
 * أو انتهت الجولة (عندها تُكشف كل البطاقات للجميع).
 */
@Serializable
data class LanPlayerView(
    val id: Int,
    val name: String,
    val isHost: Boolean,
    val connected: Boolean,
    val ready: Boolean,
    val cardRevealed: Boolean,
    val attemptsLeft: Int,
    val score: Int,
    val roundScore: Int,
    val card: FootballerDto? = null,
)

@Serializable
data class LanQuestionView(
    val sequence: Int,
    val askerId: Int,
    val targetId: Int,
    val textAr: String,
    val answer: String? = null,
)

@Serializable
data class LanGuessView(
    val sequence: Int,
    val guesserId: Int,
    val targetId: Int,
    val guessedName: String,
    val correct: Boolean,
    val attemptsLeftAfter: Int,
    val pointsAwarded: Int,
)

/** لقطة حالة الغرفة المخصصة لمستلم واحد ([yourId]). */
@Serializable
data class LanSnapshot(
    val roomCode: String,
    val phase: String,
    val yourId: Int,
    val hostId: Int,
    val currentTurnId: Int? = null,
    val stage: String? = null,
    val roundNumber: Int = 1,
    val players: List<LanPlayerView> = emptyList(),
    val questions: List<LanQuestionView> = emptyList(),
    val guesses: List<LanGuessView> = emptyList(),
) {
    val lanPhase: LanPhase get() = LanPhase.valueOf(phase)
    val you: LanPlayerView? get() = players.firstOrNull { it.id == yourId }
    val pendingQuestion: LanQuestionView?
        get() = questions.lastOrNull()?.takeIf { it.answer == null }
}

/**
 * رسالة من عميل إلى المضيف. [type] واحدة من:
 * join, ready, start, ask, answer, undo, guess, end_turn, next_round,
 * leave, ping, pong.
 */
@Serializable
data class LanClientMessage(
    val type: String,
    /** معرّف فريد لكل فعل؛ يتجاهل المضيف أي فعل مكرر بالمعرّف نفسه. */
    val actionId: String = "",
    val name: String = "",
    val code: String = "",
    val token: String = "",
    val ready: Boolean = false,
    val targetId: Int = -1,
    val questionType: String = "",
    val questionValue: String = "",
    val answer: String = "",
    val footballerId: String = "",
)

/**
 * رسالة من المضيف إلى عميل. [type] واحدة من:
 * welcome, snapshot, error, room_closed, ping, pong.
 */
@Serializable
data class LanServerMessage(
    val type: String,
    val snapshot: LanSnapshot? = null,
    val playerId: Int = -1,
    val token: String = "",
    val error: String = "",
    val roomCode: String = "",
)

/** ترميز/فك ترميز رسائل الشبكة، سطر JSON واحد لكل رسالة. */
object LanCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeClient(message: LanClientMessage): String = json.encodeToString(message)
    fun decodeClient(line: String): LanClientMessage = json.decodeFromString(line)
    fun encodeServer(message: LanServerMessage): String = json.encodeToString(message)
    fun decodeServer(line: String): LanServerMessage = json.decodeFromString(line)

    /** يحوّل سؤالًا منظمًا إلى (نوع، قيمة) قابلين للإرسال. */
    fun encodeQuestion(question: GameQuestion): Pair<String, String> = when (question) {
        is GameQuestion.Nationality -> "nationality" to question.value
        is GameQuestion.Continent -> "continent" to question.value
        is GameQuestion.PositionIs -> "position" to question.position.name
        is GameQuestion.CurrentClub -> "current_club" to question.value
        is GameQuestion.FormerClub -> "former_club" to question.value
        is GameQuestion.League -> "league" to question.value
        is GameQuestion.AgeRange -> "age" to "${question.minAge}-${question.maxAge}"
        is GameQuestion.FootIs -> "foot" to question.foot.name
        is GameQuestion.Trophy -> "trophy" to question.value
        is GameQuestion.Retired -> "retired" to question.value.toString()
        is GameQuestion.FreeText -> "free" to question.text
    }

    /** يعيد بناء السؤال عند المضيف، ويرفض أي نوع أو قيمة غير صالحة. */
    fun decodeQuestion(type: String, value: String): GameQuestion = when (type) {
        "nationality" -> GameQuestion.Nationality(value.requireNotBlank())
        "continent" -> GameQuestion.Continent(value.requireNotBlank())
        "position" -> GameQuestion.PositionIs(Position.valueOf(value))
        "current_club" -> GameQuestion.CurrentClub(value.requireNotBlank())
        "former_club" -> GameQuestion.FormerClub(value.requireNotBlank())
        "league" -> GameQuestion.League(value.requireNotBlank())
        "age" -> {
            val parts = value.split("-")
            require(parts.size == 2) { "نطاق عمر غير صالح" }
            val min = parts[0].toIntOrNull() ?: throw IllegalArgumentException("نطاق عمر غير صالح")
            val max = parts[1].toIntOrNull() ?: throw IllegalArgumentException("نطاق عمر غير صالح")
            GameQuestion.AgeRange(min, max)
        }
        "foot" -> GameQuestion.FootIs(Foot.valueOf(value))
        "trophy" -> GameQuestion.Trophy(value.requireNotBlank())
        "retired" -> GameQuestion.Retired(
            value.toBooleanStrictOrNull()
                ?: throw IllegalArgumentException("قيمة اعتزال غير صالحة"),
        )
        "free" -> GameQuestion.FreeText(value.requireNotBlank())
        else -> throw IllegalArgumentException("نوع سؤال غير معروف: $type")
    }

    private fun String.requireNotBlank(): String {
        require(isNotBlank()) { "قيمة السؤال فارغة" }
        return trim()
    }
}

/**
 * غرفة لعب عبر الشبكة المحلية عند المضيف.
 *
 * المقاعد [Seat] تُعرَّف برمز إعادة اتصال سري [Seat.token] يولّده المضيف
 * ويرسله لصاحبه مرة واحدة عند الانضمام؛ به يعود اللاعب إلى مقعده بعد أي
 * انقطاع من دون فقدان بطاقته أو نقاطه. معرّفات اللاعبين الرقمية تطابق
 * ترتيب المقاعد، وهو الترتيب نفسه الذي يستعمله [GameEngine].
 *
 * كل العمليات ترمي [IllegalArgumentException] أو [IllegalStateException]
 * برسالة عربية عند رفض فعل، ليرسلها المضيف إلى مرسل الفعل وحده.
 * هذه الفئة ليست آمنة للخيوط المتعددة؛ على طبقة الشبكة قفلها.
 */
class LanRoom(
    val roomCode: String,
    private val deck: List<Footballer>,
    private val random: Random = Random.Default,
) {
    data class Seat(
        val id: Int,
        val name: String,
        val token: String,
        var connected: Boolean = true,
        var ready: Boolean = false,
    ) {
        val isHost: Boolean get() = id == HOST_ID
    }

    private val seats = mutableListOf<Seat>()
    private var engine: GameEngine? = null

    /** آخر معرّفات أفعال عولجت لكل مقعد، لمنع تكرار إجابة أو تخمين. */
    private val processedActionIds = mutableMapOf<String, LinkedHashSet<String>>()

    val phase: LanPhase
        get() = when {
            engine == null -> LanPhase.LOBBY
            engine!!.state.phase == GamePhase.ROUND_FINISHED -> LanPhase.ROUND_FINISHED
            else -> LanPhase.IN_GAME
        }

    val playerCount: Int get() = seats.size

    /** ينشئ مقعد المضيف (اللاعب صفر) ويعيد رمزه. */
    fun createHost(name: String): Seat {
        check(seats.isEmpty()) { "الغرفة منشأة أصلًا" }
        val seat = Seat(id = HOST_ID, name = validateName(name), token = newToken())
        seats += seat
        return seat
    }

    /**
     * انضمام جديد برمز الغرفة، أو إعادة اتصال برمز مقعد معروف.
     * إعادة الاتصال مسموحة في أي مرحلة، والانضمام الجديد في الردهة فقط.
     */
    fun join(name: String, code: String, token: String): Seat {
        if (token.isNotBlank()) {
            val existing = seats.firstOrNull { it.token == token }
                ?: throw IllegalArgumentException("انتهت جلستك في هذه الغرفة؛ انضم من جديد برمز الغرفة")
            existing.connected = true
            return existing
        }
        require(code.trim() == roomCode) { "رمز الغرفة غير صحيح" }
        check(phase == LanPhase.LOBBY) { "بدأت اللعبة أصلًا؛ لا يمكن الانضمام الآن" }
        require(seats.size < GameEngine.MAX_PLAYERS) {
            "الغرفة ممتلئة (${GameEngine.MAX_PLAYERS} لاعبين)"
        }
        val cleanName = validateName(name)
        require(seats.none { it.name.equals(cleanName, ignoreCase = true) }) {
            "يوجد لاعب بهذا الاسم في الغرفة؛ اختر اسمًا مختلفًا"
        }
        val seat = Seat(id = seats.size, name = cleanName, token = newToken())
        seats += seat
        return seat
    }

    fun seatByToken(token: String): Seat? = seats.firstOrNull { it.token == token }

    /**
     * هل نُفّذ هذا الفعل من قبل بنجاح؟ (إعادة إرسال بعد انقطاع مثلًا.)
     * الفحص وحده لا يسجل شيئًا: التسجيل بعد نجاح التنفيذ فقط عبر
     * [markActionProcessed]، حتى لا يحرق فعلٌ مرفوض معرّفه فيُبتلع
     * بصمت عند إعادة إرساله بعد زوال سبب الرفض.
     * الأفعال بلا معرّف (ping/join) لا تُحجب أبدًا.
     */
    fun isActionProcessed(token: String, actionId: String): Boolean =
        actionId.isNotBlank() && processedActionIds[token]?.contains(actionId) == true

    /**
     * يسجل معرّف فعل بعد نجاح تنفيذه؛ يعيد false إذا كان مسجلًا أصلًا.
     * يجب أن يقع الفحص والتنفيذ والتسجيل تحت قفل طبقة الشبكة نفسه.
     */
    fun markActionProcessed(token: String, actionId: String): Boolean {
        if (actionId.isBlank()) return true
        val seen = processedActionIds.getOrPut(token) { LinkedHashSet() }
        if (!seen.add(actionId)) return false
        while (seen.size > 128) {
            val iterator = seen.iterator()
            iterator.next()
            iterator.remove()
        }
        return true
    }

    fun setReady(token: String, ready: Boolean) {
        seat(token).ready = ready
    }

    /** يبدأ المضيف الجولة الأولى عند اكتمال الاستعداد. */
    fun start(token: String) {
        val host = seat(token)
        require(host.isHost) { "المضيف وحده يبدأ اللعبة" }
        check(engine == null) { "اللعبة بدأت أصلًا" }
        require(seats.size >= GameEngine.MIN_PLAYERS) {
            "تحتاج الغرفة إلى لاعبين على الأقل لبدء اللعبة"
        }
        require(seats.all { it.connected }) {
            "يوجد لاعب منقطع في الردهة؛ انتظر عودته أو أخرجه قبل البدء"
        }
        require(seats.all { it.ready }) { "ليس كل اللاعبين مستعدين بعد" }
        engine = GameEngine.newGame(seats.map { it.name }, deck, random)
    }

    fun ask(token: String, targetId: Int, question: GameQuestion) {
        currentSeat(token, "طرح السؤال")
        game().askQuestion(targetId, question)
    }

    /** يجيب صاحب البطاقة المستهدفة وحده عن السؤال المعلق. */
    fun answer(token: String, answer: Answer) {
        val actor = seat(token)
        val pending = game().state.pendingQuestion
            ?: throw IllegalStateException("لا يوجد سؤال بانتظار الإجابة")
        require(actor.id == pending.targetId) { "صاحب البطاقة المستهدفة وحده يجيب عن هذا السؤال" }
        game().answerQuestion(answer)
    }

    /** يتراجع صاحب البطاقة عن إجابته إذا ضغط زرًا خاطئًا. */
    fun undoAnswer(token: String) {
        val actor = seat(token)
        val last = game().state.questions.lastOrNull()
            ?: throw IllegalStateException("لا توجد إجابة يمكن التراجع عنها الآن")
        require(actor.id == last.targetId) { "صاحب الإجابة وحده يتراجع عنها" }
        game().undoLastAnswer()
    }

    /** التخمين في الشبكة لصاحب الدور الحالي فقط، كما في اللعب على هاتف واحد. */
    fun guess(token: String, targetId: Int, footballerId: String) {
        val actor = currentSeat(token, "التخمين")
        val guessed = deck.firstOrNull { it.id == footballerId }
            ?: throw IllegalArgumentException("لاعب كرة القدم المختار غير موجود في المجموعة")
        game().guess(actor.id, targetId, guessed)
    }

    fun endTurn(token: String) {
        currentSeat(token, "إنهاء الدور")
        game().endTurn()
    }

    fun startNextRound(token: String) {
        val host = seat(token)
        require(host.isHost) { "المضيف وحده يبدأ الجولة التالية" }
        game().startNextRound(deck, random)
    }

    /** انقطع اتصال لاعب؛ يبقى مقعده وبطاقته بانتظار عودته بالرمز. */
    fun disconnect(token: String) {
        seatByToken(token)?.connected = false
    }

    /**
     * مغادرة مقصودة. في الردهة يُحذف المقعد وتُعاد ترقيم المقاعد التالية
     * (العملاء يُعرَّفون برموزهم، واللقطة التالية تحمل معرّفاتهم الجديدة).
     * أثناء اللعبة يبقى المقعد حتى لا تنهار الجولة، ويظهر منقطعًا.
     */
    fun leave(token: String) {
        val seat = seatByToken(token) ?: return
        if (phase == LanPhase.LOBBY && !seat.isHost) {
            seats.remove(seat)
            seats.forEachIndexed { index, remaining ->
                if (remaining.id != index) {
                    seats[index] = remaining.copy(id = index)
                }
            }
        } else {
            seat.connected = false
            seat.ready = false
        }
    }

    /** يخرج المضيف لاعبًا منقطعًا من الردهة قبل بدء اللعبة. */
    fun kickDisconnected(hostToken: String, playerId: Int) {
        val host = seat(hostToken)
        require(host.isHost) { "المضيف وحده يُخرج اللاعبين" }
        check(phase == LanPhase.LOBBY) { "لا إخراج بعد بدء اللعبة" }
        val target = seats.firstOrNull { it.id == playerId }
            ?: throw IllegalArgumentException("لا يوجد لاعب بهذا المعرّف")
        require(!target.isHost) { "لا يمكن إخراج المضيف" }
        require(!target.connected) { "اللاعب متصل؛ الإخراج للمنقطعين في الردهة فقط" }
        leave(target.token)
    }

    /** لقطة مخصصة لصاحب [token]؛ لا تكشف بطاقات الآخرين السرية. */
    fun snapshotFor(token: String): LanSnapshot {
        val viewer = seat(token)
        val gameState = engine?.state
        val revealAll = phase == LanPhase.ROUND_FINISHED
        val players = seats.map { seat ->
            val participant = gameState?.players?.firstOrNull { it.id == seat.id }
            val cardVisible = participant != null &&
                (seat.id == viewer.id || participant.cardRevealed || revealAll)
            LanPlayerView(
                id = seat.id,
                name = seat.name,
                isHost = seat.isHost,
                connected = seat.connected,
                ready = seat.ready,
                cardRevealed = participant?.cardRevealed ?: false,
                attemptsLeft = participant?.attemptsLeft ?: Participant.MAX_GUESS_ATTEMPTS,
                score = participant?.score ?: 0,
                roundScore = participant?.roundScore ?: 0,
                card = if (cardVisible) FootballerDto.from(participant!!.card) else null,
            )
        }
        return LanSnapshot(
            roomCode = roomCode,
            phase = phase.name,
            yourId = viewer.id,
            hostId = HOST_ID,
            currentTurnId = gameState?.currentPlayer?.id,
            stage = gameState?.stage?.name,
            roundNumber = gameState?.roundNumber ?: 1,
            players = players,
            questions = gameState?.questions?.map { record ->
                LanQuestionView(
                    sequence = record.sequence,
                    askerId = record.askerId,
                    targetId = record.targetId,
                    textAr = record.question.textAr,
                    answer = record.answer?.name,
                )
            } ?: emptyList(),
            guesses = gameState?.guesses?.map { record ->
                LanGuessView(
                    sequence = record.sequence,
                    guesserId = record.guesserId,
                    targetId = record.targetId,
                    guessedName = record.guessedName,
                    correct = record.correct,
                    attemptsLeftAfter = record.attemptsLeftAfter,
                    pointsAwarded = record.pointsAwarded,
                )
            } ?: emptyList(),
        )
    }

    private fun game(): GameEngine =
        engine ?: throw IllegalStateException("لم تبدأ اللعبة بعد")

    private fun seat(token: String): Seat =
        seatByToken(token) ?: throw IllegalArgumentException("جلسة غير معروفة في هذه الغرفة")

    private fun currentSeat(token: String, actionAr: String): Seat {
        val actor = seat(token)
        require(actor.id == game().state.currentPlayer.id) {
            "ليس دورك الآن؛ $actionAr لصاحب الدور الحالي فقط"
        }
        return actor
    }

    private fun validateName(name: String): String {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "اكتب اسمك أولًا" }
        require(clean.length <= 24) { "الاسم طويل جدًا؛ اختصرْه إلى 24 حرفًا أو أقل" }
        return clean
    }

    private fun newToken(): String = UUID.randomUUID().toString()

    companion object {
        const val HOST_ID: Int = 0

        /** رمز غرفة من أربعة أرقام يسهل قراءته بصوت عالٍ. */
        fun generateRoomCode(random: Random = Random.Default): String =
            (1000 + random.nextInt(9000)).toString()
    }
}
