package com.naoufel.guesstheplayer.engine

import kotlin.random.Random

/**
 * محرك لعبة «خمّن اللاعب».
 *
 * القواعد المنفذة:
 * - من لاعبَين إلى ستة لاعبين، ولكل لاعب بطاقة لاعب كرة قدم سرية يراها صاحبها
 *   كاملة ليجيب عن الأسئلة.
 * - الأدوار بالترتيب؛ في دورك تختار لاعبًا آخر بطاقته غير مكشوفة وتطرح عليه
 *   سؤالًا واحدًا جوابه نعم أو لا، ويجيب صاحب البطاقة: نعم / لا / لست متأكدًا.
 * - لكل لاعب ثلاث محاولات تخمين في الجولة، يمكن استخدامها في أي وقت لا يوجد
 *   فيه سؤال بانتظار الإجابة (قبل سؤالك أو بعد سماع الإجابة).
 * - التخمين الصحيح: نقطة واحدة + نقطة عن كل محاولة متبقية بعد هذه المحاولة،
 *   وتُكشف بطاقة الهدف وتخرج من الجولة.
 * - من أخطأ ثلاث مرات لا يخمّن بعدها، لكنه يستمر في طرح الأسئلة والإجابة عنها.
 * - تنتهي الجولة عند كشف كل البطاقات، أو عندما لا يعود بوسع أي لاعب تخمين
 *   بطاقة متبقية (ومن ذلك نفاد محاولات الجميع).
 *
 * الحالة [state] غير قابلة للتعديل من الخارج؛ كل عملية تستبدلها بنسخة جديدة،
 * مما يجعلها مناسبة للنشر عبر StateFlow في طبقة العرض.
 */
class GameEngine private constructor(initialState: GameState) {

    var state: GameState = initialState
        private set

    /**
     * يطرح اللاعب الحالي سؤاله الوحيد في هذا الدور على [targetId].
     * يجب أن تكون بطاقة الهدف غير مكشوفة وألا يكون الهدف هو السائل نفسه.
     */
    fun askQuestion(targetId: Int, question: GameQuestion): QuestionRecord {
        check(state.phase == GamePhase.IN_PROGRESS) { "انتهت الجولة، فلا يمكن طرح سؤال جديد" }
        check(state.stage == TurnStage.ASKING) { "لا يمكن طرح سؤال آخر قبل إنهاء السؤال الحالي" }
        val asker = state.currentPlayer
        require(targetId != asker.id) { "لا يمكنك سؤال نفسك عن بطاقتك" }
        val target = state.playerById(targetId)
        require(!target.cardRevealed) { "بطاقة ${target.name} مكشوفة أصلًا" }

        val record = QuestionRecord(
            sequence = state.questions.size + 1,
            askerId = asker.id,
            targetId = targetId,
            question = question,
        )
        state = state.copy(
            questions = state.questions + record,
            stage = TurnStage.AWAITING_ANSWER,
        )
        return record
    }

    /** يجيب صاحب البطاقة المستهدفة عن السؤال المعلق. */
    fun answerQuestion(answer: Answer): QuestionRecord {
        val pending = state.pendingQuestion
            ?: throw IllegalStateException("لا يوجد سؤال بانتظار الإجابة")
        val answered = pending.copy(answer = answer)
        state = state.copy(
            questions = state.questions.dropLast(1) + answered,
            stage = TurnStage.AFTER_ANSWER,
        )
        return answered
    }

    /**
     * يتراجع عن آخر إجابة إذا ضغط صاحب البطاقة زرًا خاطئًا، فيعود السؤال
     * نفسه بانتظار إجابته. متاح فقط قبل إنهاء الدور، حتى لا تتغير إجابة
     * بُني عليها دور لاحق.
     */
    fun undoLastAnswer(): QuestionRecord {
        check(state.phase == GamePhase.IN_PROGRESS) { "انتهت الجولة" }
        check(state.stage == TurnStage.AFTER_ANSWER) {
            "لا توجد إجابة يمكن التراجع عنها الآن"
        }
        val last = state.questions.lastOrNull()?.takeIf { it.answer != null }
            ?: throw IllegalStateException("لا توجد إجابة يمكن التراجع عنها الآن")
        val pending = last.copy(answer = null)
        state = state.copy(
            questions = state.questions.dropLast(1) + pending,
            stage = TurnStage.AWAITING_ANSWER,
        )
        return pending
    }

    /**
     * يخمّن [guesserId] هوية بطاقة [targetId].
     *
     * التخمين مسموح في أي وقت ما عدا أثناء انتظار إجابة عن سؤال مطروح،
     * حتى لا تُكشف بطاقة الهدف قبل أن يجيب صاحبها.
     */
    fun guess(guesserId: Int, targetId: Int, guessed: Footballer): GuessOutcome {
        check(state.phase == GamePhase.IN_PROGRESS) { "انتهت الجولة، فلا يمكن التخمين" }
        check(state.stage != TurnStage.AWAITING_ANSWER) {
            "انتظر إجابة السؤال المطروح قبل التخمين"
        }
        require(guesserId != targetId) { "لا يمكنك تخمين بطاقتك أنت" }
        val guesser = state.playerById(guesserId)
        val target = state.playerById(targetId)
        require(!target.cardRevealed) { "بطاقة ${target.name} مكشوفة أصلًا" }
        check(guesser.attemptsLeft > 0) { "نفدت محاولات التخمين لدى ${guesser.name}" }

        val attemptsLeftAfter = guesser.attemptsLeft - 1
        val correct = guessed.id == target.card.id
        // نقطة للتخمين الصحيح + نقطة عن كل محاولة لم تُستخدم.
        val points = if (correct) 1 + attemptsLeftAfter else 0

        val record = GuessRecord(
            sequence = state.guesses.size + 1,
            guesserId = guesserId,
            targetId = targetId,
            guessedFootballerId = guessed.id,
            guessedName = guessed.nameAr,
            correct = correct,
            attemptsLeftAfter = attemptsLeftAfter,
            pointsAwarded = points,
        )

        val updatedPlayers = state.players.map { player ->
            when (player.id) {
                guesserId -> player.copy(
                    attemptsLeft = attemptsLeftAfter,
                    score = player.score + points,
                    roundScore = player.roundScore + points,
                )
                targetId -> if (correct) player.copy(cardRevealed = true) else player
                else -> player
            }
        }

        state = state.copy(
            players = updatedPlayers,
            guesses = state.guesses + record,
        )
        finishRoundIfNeeded()
        // إذا لم يعد للاعب الحالي هدف صالح (كأن كشف آخر بطاقة لغيره قبل سؤاله)،
        // ينتقل الدور تلقائيًا إلى من يستطيع اللعب.
        if (state.phase == GamePhase.IN_PROGRESS &&
            state.validTargetsFor(state.currentPlayer.id).isEmpty()
        ) {
            advanceTurn()
        }
        return GuessOutcome(record = record, roundFinished = state.phase == GamePhase.ROUND_FINISHED)
    }

    /**
     * ينهي اللاعب الحالي دوره بعد سماع الإجابة، وينتقل الدور بالترتيب إلى
     * اللاعب التالي الذي لديه هدف صالح للسؤال.
     */
    fun endTurn() {
        check(state.phase == GamePhase.IN_PROGRESS) { "انتهت الجولة" }
        check(state.stage == TurnStage.AFTER_ANSWER) {
            "اطرح سؤالك واسمع الإجابة قبل إنهاء الدور"
        }
        advanceTurn()
    }

    /**
     * يبدأ جولة جديدة ببطاقات جديدة من [deck]، مع الاحتفاظ بالنقاط المتراكمة
     * وإعادة المحاولات إلى ثلاث لكل لاعب. يتناوب اللاعب البادئ بين الجولات.
     */
    fun startNextRound(deck: List<Footballer>, random: Random = Random.Default) {
        check(state.phase == GamePhase.ROUND_FINISHED) { "لا تبدأ جولة جديدة قبل انتهاء الحالية" }
        val cards = drawCards(deck, state.players.size, random)
        val nextRound = state.roundNumber + 1
        val players = state.players.mapIndexed { index, player ->
            player.copy(
                card = cards[index],
                cardRevealed = false,
                attemptsLeft = Participant.MAX_GUESS_ATTEMPTS,
                roundScore = 0,
            )
        }
        state = GameState(
            players = players,
            currentTurnIndex = (nextRound - 1) % players.size,
            roundNumber = nextRound,
        )
    }

    private fun advanceTurn() {
        val count = state.players.size
        var index = state.currentTurnIndex
        repeat(count) {
            index = (index + 1) % count
            val candidate = state.players[index]
            if (state.validTargetsFor(candidate.id).isNotEmpty()) {
                state = state.copy(currentTurnIndex = index, stage = TurnStage.ASKING)
                return
            }
        }
        // لا أحد يستطيع طرح سؤال: كل البطاقات مكشوفة أو لم يبق إلا بطاقة اللاعب
        // الحالي؛ عندها تكون الجولة منتهية فعليًا.
        state = state.copy(phase = GamePhase.ROUND_FINISHED)
    }

    private fun finishRoundIfNeeded() {
        if (state.allCardsRevealed || !state.someoneCanStillGuess) {
            state = state.copy(phase = GamePhase.ROUND_FINISHED)
        }
    }

    companion object {
        const val MIN_PLAYERS: Int = 2
        const val MAX_PLAYERS: Int = 6

        /** يبدأ لعبة جديدة: يوزع بطاقة سرية مختلفة على كل لاعب من [deck]. */
        fun newGame(
            playerNames: List<String>,
            deck: List<Footballer>,
            random: Random = Random.Default,
        ): GameEngine {
            val names = validateNames(playerNames)
            val cards = drawCards(deck, names.size, random)
            return fromCards(names.zip(cards))
        }

        /** يبدأ لعبة ببطاقات محددة سلفًا (للاختبارات ولأوضاع لعب مستقبلية). */
        fun fromCards(assignments: List<Pair<String, Footballer>>): GameEngine {
            val names = validateNames(assignments.map { it.first })
            require(assignments.map { it.second.id }.distinct().size == assignments.size) {
                "لا يمكن أن يحمل لاعبان البطاقة نفسها"
            }
            val players = assignments.mapIndexed { index, (name, card) ->
                Participant(id = index, name = names[index], card = card)
            }
            return GameEngine(
                GameState(players = players, currentTurnIndex = 0),
            )
        }

        private fun validateNames(playerNames: List<String>): List<String> {
            val names = playerNames.map { it.trim() }
            require(names.size in MIN_PLAYERS..MAX_PLAYERS) {
                "عدد اللاعبين يجب أن يكون بين $MIN_PLAYERS و$MAX_PLAYERS"
            }
            require(names.all { it.isNotEmpty() }) { "اسم كل لاعب مطلوب" }
            require(names.distinct().size == names.size) { "أسماء اللاعبين يجب أن تكون مختلفة" }
            return names
        }

        private fun drawCards(
            deck: List<Footballer>,
            count: Int,
            random: Random,
        ): List<Footballer> {
            require(deck.distinctBy { it.id }.size >= count) {
                "مجموعة البطاقات أصغر من عدد اللاعبين"
            }
            return deck.distinctBy { it.id }.shuffled(random).take(count)
        }
    }
}
