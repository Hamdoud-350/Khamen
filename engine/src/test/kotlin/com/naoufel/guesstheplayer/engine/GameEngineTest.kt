package com.naoufel.guesstheplayer.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class GameEngineTest {

    private fun footballer(
        id: String,
        nameAr: String = id,
        nationality: String = "الجزائر",
        continent: String = "أفريقيا",
        position: Position = Position.FORWARD,
        clubs: List<String> = listOf("النادي الحالي", "نادي سابق"),
        leagues: List<String> = listOf("الدوري الإنجليزي الممتاز"),
        birthYear: Int = 1991,
        foot: Foot = Foot.LEFT,
        trophies: List<String> = listOf("كأس أمم أفريقيا"),
        retired: Boolean = false,
    ): Footballer = Footballer(
        id = id,
        nameAr = nameAr,
        nameEn = id,
        nationality = nationality,
        continent = continent,
        position = position,
        clubs = clubs,
        leagues = leagues,
        birthYear = birthYear,
        foot = foot,
        trophies = trophies,
        retired = retired,
    )

    private val mahrez = footballer("mahrez", "رياض محرز")
    private val salah = footballer(
        "salah", "محمد صلاح",
        nationality = "مصر",
        clubs = listOf("ليفربول", "روما"),
        birthYear = 1992,
    )
    private val messi = footballer(
        "messi", "ليونيل ميسي",
        nationality = "الأرجنتين",
        continent = "أمريكا الجنوبية",
        clubs = listOf("إنتر ميامي", "برشلونة"),
        leagues = listOf("الدوري الأمريكي", "الدوري الإسباني"),
        birthYear = 1987,
        trophies = listOf("كأس العالم"),
    )
    private val courtois = footballer(
        "courtois", "تيبو كورتوا",
        nationality = "بلجيكا",
        continent = "أوروبا",
        position = Position.GOALKEEPER,
        clubs = listOf("ريال مدريد", "تشيلسي"),
        birthYear = 1992,
        foot = Foot.LEFT,
    )

    private fun twoPlayerGame(): GameEngine =
        GameEngine.fromCards(listOf("أحمد" to mahrez, "سارة" to salah))

    private fun threePlayerGame(): GameEngine =
        GameEngine.fromCards(listOf("أحمد" to mahrez, "سارة" to salah, "يوسف" to messi))

    // ---------- إنشاء اللعبة ----------

    @Test
    fun `rejects fewer than two or more than six players`() {
        assertThrows<IllegalArgumentException> {
            GameEngine.newGame(listOf("أحمد"), listOf(mahrez, salah))
        }
        assertThrows<IllegalArgumentException> {
            GameEngine.newGame(
                listOf("1", "2", "3", "4", "5", "6", "7"),
                listOf(mahrez, salah, messi, courtois, footballer("a"), footballer("b"), footballer("c")),
            )
        }
    }

    @Test
    fun `rejects blank and duplicate names`() {
        assertThrows<IllegalArgumentException> {
            GameEngine.fromCards(listOf("أحمد" to mahrez, " " to salah))
        }
        assertThrows<IllegalArgumentException> {
            GameEngine.fromCards(listOf("أحمد" to mahrez, "أحمد" to salah))
        }
    }

    @Test
    fun `deals a distinct secret card to every player`() {
        val deck = listOf(mahrez, salah, messi, courtois)
        val engine = GameEngine.newGame(listOf("أحمد", "سارة", "يوسف"), deck, Random(42))
        val dealtIds = engine.state.players.map { it.card.id }
        assertEquals(3, dealtIds.distinct().size)
        assertTrue(engine.state.players.all { it.attemptsLeft == 3 && !it.cardRevealed })
    }

    // ---------- الأسئلة والأدوار ----------

    @Test
    fun `turn order advances after answer and end of turn`() {
        val engine = threePlayerGame()
        assertEquals("أحمد", engine.state.currentPlayer.name)

        engine.askQuestion(targetId = 1, GameQuestion.Nationality("مصر"))
        assertEquals(TurnStage.AWAITING_ANSWER, engine.state.stage)
        engine.answerQuestion(Answer.YES)
        assertEquals(TurnStage.AFTER_ANSWER, engine.state.stage)
        // الدور لا ينتقل قبل أن ينهيه السائل، حتى يتمكن من التخمين بعد الإجابة.
        assertEquals("أحمد", engine.state.currentPlayer.name)

        engine.endTurn()
        assertEquals("سارة", engine.state.currentPlayer.name)

        engine.askQuestion(targetId = 2, GameQuestion.FreeText("هل فاز بكأس العالم؟"))
        engine.answerQuestion(Answer.NOT_SURE)
        engine.endTurn()
        assertEquals("يوسف", engine.state.currentPlayer.name)
    }

    @Test
    fun `only one question per turn and never about own or revealed card`() {
        val engine = threePlayerGame()
        assertThrows<IllegalArgumentException> {
            engine.askQuestion(targetId = 0, GameQuestion.Retired(false))
        }
        engine.askQuestion(targetId = 1, GameQuestion.Retired(false))
        assertThrows<IllegalStateException> {
            engine.askQuestion(targetId = 2, GameQuestion.Retired(false))
        }
        engine.answerQuestion(Answer.NO)
        engine.endTurn()

        // سارة تخمّن بطاقة أحمد فتُكشف، ثم لا يعود بالإمكان سؤالها عنها.
        engine.guess(guesserId = 1, targetId = 0, guessed = mahrez)
        assertTrue(engine.state.playerById(0).cardRevealed)
        engine.askQuestion(targetId = 2, GameQuestion.Retired(false))
        engine.answerQuestion(Answer.NO)
        engine.endTurn()
        // دور يوسف: هدفه الصالح الوحيد سارة، فأحمد مكشوف.
        assertThrows<IllegalArgumentException> {
            engine.askQuestion(targetId = 0, GameQuestion.Retired(false))
        }
    }

    @Test
    fun `question and answer history is recorded`() {
        val engine = twoPlayerGame()
        engine.askQuestion(targetId = 1, GameQuestion.CurrentClub("ليفربول"))
        engine.answerQuestion(Answer.YES)
        val record = engine.state.questions.single()
        assertEquals(0, record.askerId)
        assertEquals(1, record.targetId)
        assertEquals(Answer.YES, record.answer)
        assertEquals("هل يلعب حاليًا في ليفربول؟", record.question.textAr)
    }

    @Test
    fun `undo last answer returns the same question to awaiting answer`() {
        val engine = twoPlayerGame()
        engine.askQuestion(targetId = 1, GameQuestion.Retired(false))
        engine.answerQuestion(Answer.YES)
        val pending = engine.undoLastAnswer()
        assertEquals(null, pending.answer)
        assertEquals(TurnStage.AWAITING_ANSWER, engine.state.stage)
        assertEquals(pending, engine.state.pendingQuestion)
        // يجيب صاحب البطاقة من جديد، ثم ينتهي الدور كالمعتاد.
        engine.answerQuestion(Answer.NO)
        engine.endTurn()
        assertEquals("سارة", engine.state.currentPlayer.name)
        // بعد إنهاء الدور لا تراجع عن إجابة الدور السابق.
        assertThrows<IllegalStateException> { engine.undoLastAnswer() }
    }

    // ---------- التخمين والنقاط والمحاولات ----------

    @Test
    fun `correct first guess scores one plus unused attempts`() {
        val engine = threePlayerGame()
        val outcome = engine.guess(guesserId = 0, targetId = 1, guessed = salah)
        assertTrue(outcome.record.correct)
        // محاولة واحدة مستخدمة، فتبقى محاولتان: 1 + 2 = 3 نقاط.
        assertEquals(3, outcome.record.pointsAwarded)
        assertEquals(2, engine.state.playerById(0).attemptsLeft)
        assertEquals(3, engine.state.playerById(0).score)
        assertTrue(engine.state.playerById(1).cardRevealed)
        assertFalse(outcome.roundFinished)
    }

    @Test
    fun `correct guess after two mistakes scores only one point`() {
        val engine = threePlayerGame()
        engine.guess(guesserId = 0, targetId = 1, guessed = messi)
        engine.guess(guesserId = 0, targetId = 1, guessed = courtois)
        val outcome = engine.guess(guesserId = 0, targetId = 1, guessed = salah)
        assertEquals(1, outcome.record.pointsAwarded)
        assertEquals(0, engine.state.playerById(0).attemptsLeft)
    }

    @Test
    fun `three wrong guesses end guessing but player still asks and answers`() {
        val engine = twoPlayerGame()
        repeat(3) { engine.guess(guesserId = 0, targetId = 1, guessed = messi) }
        assertEquals(0, engine.state.playerById(0).attemptsLeft)
        assertThrows<IllegalStateException> {
            engine.guess(guesserId = 0, targetId = 1, guessed = salah)
        }
        // ما زال بوسعه طرح سؤال في دوره لأن سارة لديها محاولات، فالجولة مستمرة.
        assertEquals(GamePhase.IN_PROGRESS, engine.state.phase)
        engine.askQuestion(targetId = 1, GameQuestion.Nationality("مصر"))
        engine.answerQuestion(Answer.YES)
        engine.endTurn()
        // وما زال يجيب عن أسئلة غيره عن بطاقته.
        engine.askQuestion(targetId = 0, GameQuestion.Nationality("الجزائر"))
        engine.answerQuestion(Answer.YES)
        assertEquals(Answer.YES, engine.state.questions.last().answer)
    }

    @Test
    fun `guessing is not allowed while a question awaits its answer`() {
        val engine = twoPlayerGame()
        engine.askQuestion(targetId = 1, GameQuestion.Retired(false))
        assertThrows<IllegalStateException> {
            engine.guess(guesserId = 0, targetId = 1, guessed = salah)
        }
        engine.answerQuestion(Answer.NO)
        // بعد الإجابة يعود التخمين متاحًا قبل إنهاء الدور.
        val outcome = engine.guess(guesserId = 0, targetId = 1, guessed = salah)
        assertTrue(outcome.record.correct)
    }

    // ---------- نهاية الجولة ----------

    @Test
    fun `round ends when every card is revealed`() {
        val engine = twoPlayerGame()
        engine.guess(guesserId = 0, targetId = 1, guessed = salah)
        assertEquals(GamePhase.IN_PROGRESS, engine.state.phase)
        // بطاقة أحمد ما زالت مخفية، وسارة تستطيع تخمينها رغم كشف بطاقتها.
        val outcome = engine.guess(guesserId = 1, targetId = 0, guessed = mahrez)
        assertTrue(outcome.roundFinished)
        assertEquals(GamePhase.ROUND_FINISHED, engine.state.phase)
        assertTrue(engine.state.allCardsRevealed)
    }

    @Test
    fun `round ends when nobody has attempts left`() {
        val engine = twoPlayerGame()
        repeat(3) { engine.guess(guesserId = 0, targetId = 1, guessed = messi) }
        assertEquals(GamePhase.IN_PROGRESS, engine.state.phase)
        repeat(3) { engine.guess(guesserId = 1, targetId = 0, guessed = messi) }
        assertEquals(GamePhase.ROUND_FINISHED, engine.state.phase)
        assertFalse(engine.state.allCardsRevealed)
    }

    @Test
    fun `round ends instead of deadlocking when only the attempt holder is unrevealed`() {
        // أحمد وحده غير مكشوف ولديه محاولات، لكنه لا يستطيع تخمين بطاقته،
        // وسارة نفدت محاولاتها: لا أحد يستطيع كشف البطاقة الأخيرة.
        val engine = twoPlayerGame()
        engine.guess(guesserId = 0, targetId = 1, guessed = salah)
        repeat(3) { engine.guess(guesserId = 1, targetId = 0, guessed = messi) }
        assertEquals(GamePhase.ROUND_FINISHED, engine.state.phase)
    }

    @Test
    fun `next round keeps scores resets attempts and rotates starter`() {
        val engine = twoPlayerGame()
        engine.guess(guesserId = 0, targetId = 1, guessed = salah)
        engine.guess(guesserId = 1, targetId = 0, guessed = mahrez)
        assertEquals(GamePhase.ROUND_FINISHED, engine.state.phase)

        engine.startNextRound(listOf(mahrez, salah, messi, courtois), Random(7))
        assertEquals(2, engine.state.roundNumber)
        assertEquals(3, engine.state.playerById(0).score)
        assertEquals(0, engine.state.playerById(0).roundScore)
        assertTrue(engine.state.players.all { it.attemptsLeft == 3 && !it.cardRevealed })
        assertEquals("سارة", engine.state.currentPlayer.name)
        assertTrue(engine.state.questions.isEmpty() && engine.state.guesses.isEmpty())
    }

    // ---------- تقييم الأسئلة المنظمة ----------

    @Test
    fun `structured questions evaluate against a card`() {
        val year = 2026
        assertTrue(GameQuestion.Nationality("الجزائر").matches(mahrez, year) == true)
        assertTrue(GameQuestion.Continent("أفريقيا").matches(mahrez, year) == true)
        assertTrue(GameQuestion.PositionIs(Position.FORWARD).matches(mahrez, year) == true)
        assertTrue(GameQuestion.CurrentClub("النادي الحالي").matches(mahrez, year) == true)
        assertTrue(GameQuestion.FormerClub("نادي سابق").matches(mahrez, year) == true)
        assertTrue(GameQuestion.League("الدوري الإنجليزي الممتاز").matches(mahrez, year) == true)
        assertTrue(GameQuestion.AgeRange(30, 40).matches(mahrez, year) == true)
        assertTrue(GameQuestion.FootIs(Foot.LEFT).matches(mahrez, year) == true)
        assertTrue(GameQuestion.Trophy("كأس أمم أفريقيا").matches(mahrez, year) == true)
        assertTrue(GameQuestion.Retired(false).matches(mahrez, year) == true)
        assertFalse(GameQuestion.Nationality("مصر").matches(mahrez, year) == true)
        assertNull(GameQuestion.FreeText("هل هو سريع؟").matches(mahrez, year))
    }

    @Test
    fun `search normalization ignores diacritics and hamza variants`() {
        assertEquals(normalizeForSearch("إسلام سليماني"), normalizeForSearch("اسلام سليماني"))
        assertEquals(normalizeForSearch("Mbappé"), normalizeForSearch("mbappe"))
    }

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (throwable: Throwable) {
            if (throwable is T) return
            throw AssertionError("توقعت ${T::class.simpleName} لكن حدث ${throwable::class.simpleName}", throwable)
        }
        fail("توقعت ${T::class.simpleName} لكن لم يحدث أي استثناء")
    }
}
