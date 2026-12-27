package com.naoufel.guesstheplayer.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.naoufel.guesstheplayer.engine.Answer
import com.naoufel.guesstheplayer.engine.Footballer
import com.naoufel.guesstheplayer.engine.GameEngine
import com.naoufel.guesstheplayer.engine.GamePhase
import com.naoufel.guesstheplayer.engine.GameQuestion
import com.naoufel.guesstheplayer.engine.GameState
import com.naoufel.guesstheplayer.engine.GuessRecord
import com.naoufel.guesstheplayer.engine.LanClientMessage
import com.naoufel.guesstheplayer.engine.LanCodec
import com.naoufel.guesstheplayer.engine.normalizeForSearch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Year

/** شاشات وضع اللعب على هاتف واحد بالتناوب. */
enum class AppScreen {
    HOME,
    HAND_TO_REVEAL,
    REVEAL_CARD,
    HAND_TO_TURN,
    TURN,
    HAND_TO_ANSWER,
    ANSWER,
    HAND_BACK_TO_ASKER,
    AFTER_ANSWER,
    ROUND_END,
    LAN,
}

data class GameUiState(
    val screen: AppScreen = AppScreen.HOME,
    val playerCount: Int = 2,
    val names: List<String> = List(GameEngine.MAX_PLAYERS) { "" },
    val game: GameState? = null,
    val revealIndex: Int = 0,
    val message: String? = null,
    val lastGuess: GuessRecord? = null,
)

/**
 * نموذج العرض: يحتفظ بمحرك اللعبة وينشر حالته عبر StateFlow.
 * شاشات «مرّر الهاتف» جزء من الحالة حتى لا تظهر بطاقة أي لاعب لغيره.
 */
class GameViewModel(
    private val deck: List<Footballer>,
    appContext: Context? = null,
) : ViewModel() {

    /** جلسة اللعب عبر الشبكة المحلية (مضيف أو عميل)، منفصلة عن وضع هاتف واحد. */
    val lanSession: LanSession = LanSession(deck, appContext)
    val lanState: StateFlow<LanUiState> = lanSession.state

    private var engine: GameEngine? = null

    private val _uiState = MutableStateFlow(GameUiState())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    val currentYear: Int = Year.now().value

    // قيم مقترحة في منشئ الأسئلة، مستخرجة من مجموعة البطاقات نفسها.
    val nationalities: List<String> = deck.map { it.nationality }.distinct().sorted()
    val continents: List<String> = deck.map { it.continent }.distinct().sorted()
    val clubs: List<String> = deck.flatMap { it.clubs }.distinct().sorted()
    val leagues: List<String> = deck.flatMap { it.leagues }.distinct().sorted()
    val trophies: List<String> = deck.flatMap { it.trophies }.distinct().sorted()

    fun setPlayerCount(count: Int) {
        _uiState.update {
            it.copy(
                playerCount = count.coerceIn(GameEngine.MIN_PLAYERS, GameEngine.MAX_PLAYERS),
                message = null,
            )
        }
    }

    /** يضيف مقعد لاعب جديد في إعداد اللعب الجماعي، حتى ستة لاعبين. */
    fun addPlayer() {
        _uiState.update { state ->
            if (state.playerCount >= GameEngine.MAX_PLAYERS) {
                state
            } else {
                state.copy(playerCount = state.playerCount + 1, message = null)
            }
        }
    }

    /** يحذف مقعد لاعب من الإعداد مع إزاحة الأسماء التالية، ولا ينزل عن لاعبين. */
    fun removePlayer(index: Int) {
        _uiState.update { state ->
            if (state.playerCount <= GameEngine.MIN_PLAYERS || index !in 0 until state.playerCount) {
                state
            } else {
                val names = state.names.toMutableList()
                names.removeAt(index)
                names += ""
                state.copy(
                    playerCount = state.playerCount - 1,
                    names = names,
                    message = null,
                )
            }
        }
    }

    fun setName(index: Int, name: String) {
        _uiState.update { state ->
            state.copy(
                names = state.names.mapIndexed { i, old -> if (i == index) name else old },
                message = null,
            )
        }
    }

    fun startGame() {
        val state = _uiState.value
        runEngineAction {
            val created = GameEngine.newGame(
                playerNames = state.names.take(state.playerCount),
                deck = deck,
            )
            engine = created
            _uiState.update {
                it.copy(
                    screen = AppScreen.HAND_TO_REVEAL,
                    game = created.state,
                    revealIndex = 0,
                    message = null,
                    lastGuess = null,
                )
            }
        }
    }

    /** صاحب البطاقة التالية استلم الهاتف، فتظهر له شاشة قلب البطاقة. */
    fun revealReady() {
        _uiState.update { it.copy(screen = AppScreen.REVEAL_CARD) }
    }

    /** أخفى اللاعب بطاقته؛ ننتقل إلى اللاعب التالي أو إلى أول دور. */
    fun revealDone() {
        _uiState.update { state ->
            val game = state.game ?: return@update state
            if (state.revealIndex + 1 < game.players.size) {
                state.copy(
                    screen = AppScreen.HAND_TO_REVEAL,
                    revealIndex = state.revealIndex + 1,
                )
            } else {
                state.copy(screen = AppScreen.HAND_TO_TURN)
            }
        }
    }

    fun turnReady() {
        _uiState.update { it.copy(screen = AppScreen.TURN) }
    }

    fun askQuestion(targetId: Int, question: GameQuestion) {
        val current = engine ?: return
        runEngineAction {
            current.askQuestion(targetId, question)
            publish(current, AppScreen.HAND_TO_ANSWER)
        }
    }

    fun answerReady() {
        _uiState.update { it.copy(screen = AppScreen.ANSWER) }
    }

    fun answerQuestion(answer: Answer) {
        val current = engine ?: return
        runEngineAction {
            current.answerQuestion(answer)
            publish(current, AppScreen.HAND_BACK_TO_ASKER)
        }
    }

    fun askerReady() {
        _uiState.update { it.copy(screen = AppScreen.AFTER_ANSWER) }
    }

    /**
     * ضغط المجيب زر إجابة خاطئًا: نمسح الإجابة ونعيد الهاتف إليه عبر شاشة
     * التسليم، فلا يغيّر السائل الإجابة بنفسه.
     */
    fun undoAnswer() {
        val current = engine ?: return
        runEngineAction {
            current.undoLastAnswer()
            publish(current, AppScreen.HAND_TO_ANSWER)
        }
    }

    /**
     * يخمّن اللاعب الحالي بطاقة هدف يختاره. متاح قبل طرح السؤال وبعد سماع
     * الإجابة، أي في أي وقت لا يوجد فيه سؤال بانتظار الإجابة.
     */
    fun guess(targetId: Int, guessed: Footballer) {
        val current = engine ?: return
        runEngineAction {
            val guesserId = current.state.currentPlayer.id
            val outcome = current.guess(guesserId, targetId, guessed)
            val nextScreen = when {
                outcome.roundFinished -> AppScreen.ROUND_END
                // قد ينقل المحرك الدور تلقائيًا إذا لم يبق للاعب الحالي هدف صالح.
                current.state.currentPlayer.id != guesserId -> AppScreen.HAND_TO_TURN
                else -> _uiState.value.screen
            }
            _uiState.update {
                it.copy(
                    screen = nextScreen,
                    game = current.state,
                    lastGuess = outcome.record,
                    message = null,
                )
            }
        }
    }

    fun endTurn() {
        val current = engine ?: return
        runEngineAction {
            current.endTurn()
            val nextScreen = if (current.state.phase == GamePhase.ROUND_FINISHED) {
                AppScreen.ROUND_END
            } else {
                AppScreen.HAND_TO_TURN
            }
            publish(current, nextScreen)
        }
    }

    fun startNextRound() {
        val current = engine ?: return
        runEngineAction {
            current.startNextRound(deck)
            _uiState.update {
                it.copy(
                    screen = AppScreen.HAND_TO_REVEAL,
                    game = current.state,
                    revealIndex = 0,
                    message = null,
                    lastGuess = null,
                )
            }
        }
    }

    fun backHome() {
        engine = null
        _uiState.update {
            it.copy(screen = AppScreen.HOME, game = null, message = null, lastGuess = null)
        }
    }


    // ------------------------------------------------------------------
    // اللعب عبر الشبكة المحلية LAN
    // ------------------------------------------------------------------

    fun openLan() {
        _uiState.update { it.copy(screen = AppScreen.LAN, message = null) }
        lanSession.startDiscovery()
    }

    fun closeLanSetup() {
        lanSession.stopDiscovery()
        _uiState.update { it.copy(screen = AppScreen.HOME, message = null) }
    }

    fun lanCreateRoom(name: String) {
        lanSession.stopDiscovery()
        lanSession.startHosting(name)
    }

    fun lanJoinRoom(name: String, ip: String, port: Int, code: String) {
        lanSession.stopDiscovery()
        lanSession.joinRoom(name, ip, port, code)
    }

    /** يوجّه فعل شبكة إلى المضيف محليًا أو عبر الاتصال، بحسب دور هذا الهاتف. */
    fun lanAction(message: LanClientMessage) {
        when (lanSession.state.value.mode) {
            LanMode.HOST -> lanSession.hostAction(message)
            LanMode.CLIENT -> lanSession.clientAction(message)
            LanMode.NONE -> lanSession.surfaceError(
                "لا توجد جلسة شبكة نشطة؛ أنشئ غرفة أو انضم إلى غرفة أولًا.",
            )
        }
    }

    fun lanAsk(targetId: Int, question: GameQuestion) {
        val (type, value) = LanCodec.encodeQuestion(question)
        lanAction(
            LanClientMessage(
                type = "ask",
                targetId = targetId,
                questionType = type,
                questionValue = value,
            ),
        )
    }

    fun lanLeaveOrClose() {
        when (lanSession.state.value.mode) {
            LanMode.HOST -> lanSession.closeRoom()
            LanMode.CLIENT -> lanSession.leaveRoom()
            LanMode.NONE -> Unit
        }
        lanSession.startDiscovery()
    }

    override fun onCleared() {
        lanSession.dispose()
        super.onCleared()
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun clearLastGuess() {
        _uiState.update { it.copy(lastGuess = null) }
    }

    /** اقتراحات إكمال تلقائي بالعربية أو الإنجليزية من الأسماء والألقاب. */
    fun searchFootballers(query: String, limit: Int = 8): List<Footballer> {
        val normalizedQuery = normalizeForSearch(query)
        if (normalizedQuery.isEmpty()) return emptyList()
        return deck
            .filter { footballer ->
                footballer.searchableNames.any { normalizeForSearch(it).contains(normalizedQuery) }
            }
            .take(limit)
    }

    private fun publish(engine: GameEngine, screen: AppScreen) {
        _uiState.update { it.copy(screen = screen, game = engine.state, message = null) }
    }

    private inline fun runEngineAction(action: () -> Unit) {
        try {
            action()
        } catch (error: IllegalArgumentException) {
            showMessage(error.message)
        } catch (error: IllegalStateException) {
            showMessage(error.message)
        }
    }

    private fun showMessage(message: String?) {
        _uiState.update { it.copy(message = message ?: "حدث خطأ غير متوقع") }
    }
}

class GameViewModelFactory(
    private val deck: List<Footballer>,
    private val appContext: Context? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(GameViewModel::class.java)) {
            "نموذج عرض غير معروف: ${modelClass.name}"
        }
        return GameViewModel(deck, appContext) as T
    }
}
