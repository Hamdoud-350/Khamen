package com.naoufel.guesstheplayer.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class LanRoomTest {

    private fun footballer(id: String): Footballer = Footballer(
        id = id,
        nameAr = id,
        nameEn = id,
        nationality = "الجزائر",
        continent = "أفريقيا",
        position = Position.FORWARD,
        clubs = listOf("النادي الحالي"),
        leagues = listOf("الدوري"),
        birthYear = 1995,
        foot = Foot.RIGHT,
    )

    private val deck = (1..12).map { footballer("player-$it") }

    private fun startedRoom(): Triple<LanRoom, LanRoom.Seat, LanRoom.Seat> {
        val room = LanRoom("1234", deck, Random(42))
        val host = room.createHost("المضيف")
        val guest = room.join("الضيف", "1234", "")
        room.setReady(host.token, true)
        room.setReady(guest.token, true)
        room.start(host.token)
        return Triple(room, host, guest)
    }

    @Test
    fun wrongRoomCodeIsRejected() {
        val room = LanRoom("1234", deck)
        room.createHost("المضيف")
        try {
            room.join("الضيف", "9999", "")
            fail("كان يجب رفض رمز الغرفة الخاطئ")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("رمز الغرفة"))
        }
    }

    @Test
    fun duplicateNameIsRejected() {
        val room = LanRoom("1234", deck)
        room.createHost("نوفل")
        try {
            room.join("نوفل", "1234", "")
            fail("كان يجب رفض الاسم المكرر")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("بهذا الاسم"))
        }
    }

    @Test
    fun snapshotHidesOtherPlayersCards() {
        val (room, host, guest) = startedRoom()
        val hostView = room.snapshotFor(host.token)
        val guestView = room.snapshotFor(guest.token)

        assertNotNull("بطاقة صاحب اللقطة ظاهرة له", hostView.you!!.card)
        assertNull(
            "بطاقة الضيف سرية عن المضيف",
            hostView.players.first { it.id == guest.id }.card,
        )
        assertNotNull(guestView.you!!.card)
        assertNull(
            "بطاقة المضيف سرية عن الضيف",
            guestView.players.first { it.id == host.id }.card,
        )
        // البطاقتان مختلفتان فعلًا.
        assertFalse(hostView.you!!.card!!.id == guestView.you!!.card!!.id)
    }

    @Test
    fun startRequiresEveryoneReady() {
        val room = LanRoom("1234", deck)
        val host = room.createHost("المضيف")
        room.join("الضيف", "1234", "")
        room.setReady(host.token, true)
        try {
            room.start(host.token)
            fail("كان يجب رفض البدء قبل استعداد الجميع")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("مستعدين"))
        }
    }

    @Test
    fun onlyHostStartsAndOnlyCurrentPlayerAsks() {
        val room = LanRoom("1234", deck, Random(7))
        val host = room.createHost("المضيف")
        val guest = room.join("الضيف", "1234", "")
        room.setReady(host.token, true)
        room.setReady(guest.token, true)
        try {
            room.start(guest.token)
            fail("كان يجب رفض بدء الضيف للعبة")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("المضيف وحده"))
        }
        room.start(host.token)
        // الدور الأول للمضيف؛ لا يستطيع الضيف السؤال الآن.
        try {
            room.ask(guest.token, host.id, GameQuestion.Retired(false))
            fail("كان يجب رفض سؤال غير صاحب الدور")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("ليس دورك"))
        }
    }

    @Test
    fun fullTurnFlowAskAnswerUndoGuessEndTurn() {
        val (room, host, guest) = startedRoom()
        val guestCardId = room.snapshotFor(guest.token).you!!.card!!.id

        room.ask(host.token, guest.id, GameQuestion.PositionIs(Position.FORWARD))
        var view = room.snapshotFor(guest.token)
        assertEquals(TurnStage.AWAITING_ANSWER.name, view.stage)
        assertNotNull(view.pendingQuestion)

        // السائل لا يجيب عن سؤاله بنفسه.
        try {
            room.answer(host.token, Answer.YES)
            fail("كان يجب رفض إجابة السائل")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("وحده يجيب"))
        }

        room.answer(guest.token, Answer.NO)
        room.undoAnswer(guest.token)
        view = room.snapshotFor(host.token)
        assertEquals(TurnStage.AWAITING_ANSWER.name, view.stage)
        assertNull(view.pendingQuestion!!.answer)

        room.answer(guest.token, Answer.YES)
        // تخمين خاطئ يستهلك محاولة ولا يكشف البطاقة.
        val wrongId = deck.first { it.id != guestCardId }.id
        room.guess(host.token, guest.id, wrongId)
        view = room.snapshotFor(host.token)
        assertEquals(2, view.you!!.attemptsLeft)
        assertFalse(view.players.first { it.id == guest.id }.cardRevealed)
        assertNull(view.players.first { it.id == guest.id }.card)

        room.endTurn(host.token)
        view = room.snapshotFor(guest.token)
        assertEquals(guest.id, view.currentTurnId)
        assertEquals(TurnStage.ASKING.name, view.stage)
    }

    @Test
    fun correctGuessRevealsCardToEveryone() {
        val (room, host, guest) = startedRoom()
        val guestCardId = room.snapshotFor(guest.token).you!!.card!!.id
        room.guess(host.token, guest.id, guestCardId)
        val view = room.snapshotFor(host.token)
        val guestView = view.players.first { it.id == guest.id }
        assertTrue(guestView.cardRevealed)
        assertEquals(guestCardId, guestView.card!!.id)
        assertTrue(view.you!!.score > 0)
    }

    @Test
    fun reconnectWithTokenRestoresSeatAndCard() {
        val (room, host, guest) = startedRoom()
        val cardBefore = room.snapshotFor(guest.token).you!!.card!!.id
        room.disconnect(guest.token)
        assertFalse(room.snapshotFor(host.token).players.first { it.id == guest.id }.connected)

        // انضمام جديد أثناء اللعبة مرفوض، لكن إعادة الاتصال بالرمز مسموحة.
        try {
            room.join("دخيل", "1234", "")
            fail("كان يجب رفض الانضمام الجديد أثناء اللعبة")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("بدأت اللعبة"))
        }
        val rejoined = room.join("الضيف", "", guest.token)
        assertEquals(guest.id, rejoined.id)
        assertTrue(room.snapshotFor(host.token).players.first { it.id == guest.id }.connected)
        assertEquals(cardBefore, room.snapshotFor(guest.token).you!!.card!!.id)
    }

    @Test
    fun leavingLobbyRenumbersSeats() {
        val room = LanRoom("1234", deck)
        val host = room.createHost("المضيف")
        val first = room.join("الأول", "1234", "")
        val second = room.join("الثاني", "1234", "")
        room.leave(first.token)
        val view = room.snapshotFor(second.token)
        assertEquals(2, view.players.size)
        assertEquals(1, view.yourId)
        assertEquals(host.id, view.hostId)
    }

    @Test
    fun protocolMessagesRoundTrip() {
        val client = LanClientMessage(
            type = "ask",
            targetId = 1,
            questionType = "age",
            questionValue = "20-30",
        )
        assertEquals(client, LanCodec.decodeClient(LanCodec.encodeClient(client)))

        val (room, host, _) = startedRoom()
        val server = LanServerMessage(
            type = "snapshot",
            snapshot = room.snapshotFor(host.token),
            playerId = host.id,
            token = host.token,
            roomCode = room.roomCode,
        )
        assertEquals(server, LanCodec.decodeServer(LanCodec.encodeServer(server)))
    }

    @Test
    fun everyQuestionTypeRoundTrips() {
        val questions = listOf(
            GameQuestion.Nationality("الجزائر"),
            GameQuestion.Continent("أفريقيا"),
            GameQuestion.PositionIs(Position.DEFENDER),
            GameQuestion.CurrentClub("ريال مدريد"),
            GameQuestion.FormerClub("برشلونة"),
            GameQuestion.League("الدوري الإنجليزي الممتاز"),
            GameQuestion.AgeRange(20, 30),
            GameQuestion.FootIs(Foot.LEFT),
            GameQuestion.Trophy("كأس العالم"),
            GameQuestion.Retired(true),
            GameQuestion.FreeText("هل لعب في كأس العالم؟"),
        )
        questions.forEach { question ->
            val (type, value) = LanCodec.encodeQuestion(question)
            assertEquals(question, LanCodec.decodeQuestion(type, value))
        }
    }

    @Test
    fun duplicateActionIdsAreIgnoredPerSeat() {
        val (room, host, guest) = startedRoom()
        assertTrue(room.markActionProcessed(host.token, "action-1"))
        assertFalse("الفعل نفسه لا يُنفذ مرتين", room.markActionProcessed(host.token, "action-1"))
        assertTrue("المعرّف نفسه عند لاعب آخر فعل مختلف", room.markActionProcessed(guest.token, "action-1"))
        assertTrue("الأفعال بلا معرّف لا تُحجب", room.markActionProcessed(host.token, ""))
        assertTrue(room.markActionProcessed(host.token, ""))
    }

    @Test
    fun guestQuestionOverTheWireReachesHostAsPending() {
        val (room, host, guest) = startedRoom()
        // دور المضيف أولًا: يسأل، يجيب الضيف، ينتهي الدور.
        room.ask(host.token, guest.id, GameQuestion.Retired(false))
        room.answer(guest.token, Answer.YES)
        room.endTurn(host.token)
        // الضيف يرسل سؤاله كما عبر الشبكة: ترميز ثم فك عند المضيف.
        val (type, value) = LanCodec.encodeQuestion(GameQuestion.PositionIs(Position.FORWARD))
        val wire = LanCodec.decodeClient(
            LanCodec.encodeClient(
                LanClientMessage(
                    type = "ask",
                    actionId = "ask-1",
                    targetId = host.id,
                    questionType = type,
                    questionValue = value,
                ),
            ),
        )
        assertTrue(room.markActionProcessed(guest.token, wire.actionId))
        room.ask(
            guest.token,
            wire.targetId,
            LanCodec.decodeQuestion(wire.questionType, wire.questionValue),
        )
        val hostView = room.snapshotFor(host.token)
        assertEquals(TurnStage.AWAITING_ANSWER.name, hostView.stage)
        assertNotNull(hostView.pendingQuestion)
        assertEquals(guest.id, hostView.pendingQuestion!!.askerId)
        assertEquals(host.id, hostView.pendingQuestion!!.targetId)
        // إعادة إرسال الفعل نفسه بعد انقطاع لا تكرر السؤال.
        assertFalse(room.markActionProcessed(guest.token, wire.actionId))
        assertEquals(2, hostView.questions.size)
    }

    @Test
    fun rejectedAskDoesNotBurnItsActionId() {
        val (room, host, guest) = startedRoom()
        // الضيف يسأل قبل دوره فيُرفض؛ معرّف فعله يجب ألا يُسجل،
        // وإلا ابتُلعت إعادة الإرسال بصمت بعد أن يأتي دوره.
        assertFalse(room.isActionProcessed(guest.token, "ask-retry"))
        try {
            room.ask(guest.token, host.id, GameQuestion.Retired(true))
            fail("كان يجب رفض سؤال الضيف قبل دوره")
        } catch (expected: IllegalArgumentException) {
            // متوقع: ليس دوره بعد
        }
        assertFalse(
            "فعل مرفوض لا يحرق معرّفه",
            room.isActionProcessed(guest.token, "ask-retry"),
        )
        // يلعب المضيف دوره كاملًا، ثم ينجح سؤال الضيف بالمعرّف نفسه.
        room.ask(host.token, guest.id, GameQuestion.Retired(false))
        room.answer(guest.token, Answer.YES)
        room.endTurn(host.token)
        room.ask(guest.token, host.id, GameQuestion.Retired(true))
        assertTrue(room.markActionProcessed(guest.token, "ask-retry"))
        assertTrue(room.isActionProcessed(guest.token, "ask-retry"))
        val hostView = room.snapshotFor(host.token)
        assertEquals(guest.id, hostView.pendingQuestion!!.askerId)
        assertEquals(host.id, hostView.pendingQuestion!!.targetId)
    }

    @Test
    fun hostQuestionIsPendingInGuestSnapshot() {
        val (room, host, guest) = startedRoom()
        room.ask(host.token, guest.id, GameQuestion.PositionIs(Position.FORWARD))
        // لقطة الضيف نفسها تحمل السؤال المعلق موجهًا إليه، فيظهر على هاتفه.
        val guestView = room.snapshotFor(guest.token)
        assertEquals(TurnStage.AWAITING_ANSWER.name, guestView.stage)
        assertNotNull(guestView.pendingQuestion)
        assertEquals(host.id, guestView.pendingQuestion!!.askerId)
        assertEquals(guest.id, guestView.pendingQuestion!!.targetId)
        assertTrue(guestView.pendingQuestion!!.textAr.isNotBlank())
        // وترميز اللقطة عبر الشبكة لا يفقد السؤال.
        val wire = LanCodec.decodeServer(
            LanCodec.encodeServer(
                LanServerMessage(type = "snapshot", snapshot = guestView),
            ),
        )
        assertEquals(
            guestView.pendingQuestion,
            wire.snapshot!!.pendingQuestion,
        )
    }

    @Test
    fun roomCodeIsFourDigits() {
        repeat(50) {
            val code = LanRoom.generateRoomCode(Random(it))
            assertEquals(4, code.length)
            assertTrue(code.all { char -> char.isDigit() })
        }
    }
}
