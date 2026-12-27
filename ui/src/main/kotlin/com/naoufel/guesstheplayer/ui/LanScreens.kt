package com.naoufel.guesstheplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naoufel.guesstheplayer.engine.Answer
import com.naoufel.guesstheplayer.engine.Footballer
import com.naoufel.guesstheplayer.engine.GameEngine
import com.naoufel.guesstheplayer.engine.LanClientMessage
import com.naoufel.guesstheplayer.engine.LanPhase
import com.naoufel.guesstheplayer.engine.LanPlayerView
import com.naoufel.guesstheplayer.engine.LanSnapshot
import com.naoufel.guesstheplayer.engine.TurnStage

/**
 * شاشات اللعب عبر الشبكة المحلية: إنشاء غرفة أو الانضمام إليها، الردهة،
 * ثم اللعب المتزامن حيث يرى كل لاعب بطاقته السرية على هاتفه وحده.
 */
@Composable
internal fun LanScreen(viewModel: GameViewModel) {
    val lan by viewModel.lanState.collectAsStateWithLifecycle()
    val snapshot = lan.snapshot
    var confirmingExit by remember { mutableStateOf(false) }

    // زر الرجوع: في الإعداد يعود للرئيسية، وداخل غرفة يطلب تأكيدًا
    // حتى لا تنتهي الجلسة بضغطة عابرة.
    BackHandler {
        if (snapshot == null) {
            viewModel.closeLanSetup()
        } else {
            confirmingExit = true
        }
    }

    when {
        snapshot == null -> LanSetupScreen(viewModel, lan)
        snapshot.lanPhase == LanPhase.LOBBY -> LanLobbyScreen(viewModel, lan, snapshot)
        else -> LanGameScreen(viewModel, lan, snapshot)
    }

    if (confirmingExit && snapshot != null) {
        ExitConfirmDialog(
            isHost = lan.isHost,
            onConfirm = {
                confirmingExit = false
                viewModel.lanLeaveOrClose()
            },
            onDismiss = { confirmingExit = false },
        )
    }
    lan.error?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel.lanSession::clearError,
            title = { Text("تنبيه") },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = viewModel.lanSession::clearError) { Text("حسنًا") }
            },
        )
    }
    lan.closedMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel.lanSession::clearClosedMessage,
            title = { Text("انتهت جلسة الشبكة") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel.lanSession::clearClosedMessage) {
                    Text("حسنًا")
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// الإعداد: إنشاء غرفة أو الانضمام
// ---------------------------------------------------------------------------

@Composable
private fun LanSetupScreen(viewModel: GameViewModel, lan: LanUiState) {
    var name by remember { mutableStateOf(lan.myName) }
    var manualIp by remember { mutableStateOf("") }
    var manualCode by remember { mutableStateOf("") }
    var selectedRoom by remember { mutableStateOf<DiscoveredRoom?>(null) }

    ScreenColumn {
        ScreenTitle("🌐 اللعب عبر LAN", "نفس Wi-Fi أو نقطة اتصال — بلا إنترنت")

        SectionCard("اسمك في الغرفة") {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("اسمك") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        SectionCard("إنشاء غرفة") {
            if (lan.localIps.isNotEmpty()) {
                Text(
                    text = "عناوين هاتفك على الشبكة: ${lan.localIps.joinToString("، ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PrimaryAction(
                text = if (lan.connecting) "جارٍ إنشاء الغرفة..." else "إنشاء غرفة",
                enabled = name.isNotBlank() && !lan.connecting,
            ) { viewModel.lanCreateRoom(name) }
        }

        SectionCard("الانضمام إلى غرفة") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (lan.discovering) CircularProgressIndicator()
                Text(
                    text = if (lan.discovered.isEmpty()) {
                        "جارٍ البحث عن غرف على شبكتك... إن لم تظهر غرفة، " +
                            "أدخل عنوان IP ورمز الغرفة يدويًا في الأسفل."
                    } else {
                        "غرف مكتشفة على شبكتك، اختر واحدة:"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            lan.discovered.forEach { room ->
                val selected = selectedRoom?.ip == room.ip && selectedRoom?.code == room.code
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Glass.fill
                            },
                        )
                        .clickable { selectedRoom = room }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "غرفة ${room.hostName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = "الرمز ${room.code} • ${room.ip}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Text(
                        text = if (selected) "مختارة ✓" else "اختر",
                        fontWeight = FontWeight.Bold,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
            PrimaryAction(
                text = if (lan.connecting) "جارٍ الاتصال..." else "انضم إلى الغرفة المختارة",
                enabled = name.isNotBlank() && selectedRoom != null && !lan.connecting,
            ) {
                selectedRoom?.let { room ->
                    viewModel.lanJoinRoom(name, room.ip, room.port, room.code)
                }
            }

            Text(
                text = "أو يدويًا (مفيد مع نقطة الاتصال): اطلب من المضيف عنوان IP " +
                    "الظاهر في شاشة غرفته ورمز الغرفة، وأدخلهما هنا.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = manualIp,
                onValueChange = { manualIp = it.filter { char -> char.isDigit() || char == '.' } },
                label = { Text("عنوان IP للمضيف، مثل 192.168.1.5") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = manualCode,
                onValueChange = { manualCode = it.filter { char -> char.isDigit() }.take(4) },
                label = { Text("رمز الغرفة (أربعة أرقام)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
            SecondaryAction(
                text = "انضم يدويًا",
                enabled = name.isNotBlank() && manualIp.isNotBlank() &&
                    manualCode.length == 4 && !lan.connecting,
            ) {
                viewModel.lanJoinRoom(name, manualIp, LanPorts.TCP, manualCode)
            }
        }

        Text(
            text = "لا اتصال؟ أوقف VPN، أو جرّب نقطة اتصال هاتف المضيف، وأبقِ شاشته مفتوحة.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        SecondaryAction("العودة إلى الشاشة الرئيسية") { viewModel.closeLanSetup() }
    }
}

// ---------------------------------------------------------------------------
// الردهة
// ---------------------------------------------------------------------------

@Composable
private fun LanLobbyScreen(viewModel: GameViewModel, lan: LanUiState, snapshot: LanSnapshot) {
    val clipboard = LocalClipboardManager.current
    val you = snapshot.you
    var confirmingExit by remember { mutableStateOf(false) }
    val allReady = snapshot.players.size >= GameEngine.MIN_PLAYERS &&
        snapshot.players.all { it.ready && it.connected }

    ScreenColumn {
        ScreenTitle("ردهة الغرفة", "بانتظار انضمام اللاعبين واستعدادهم")
        ConnectionStatusCard(lan, snapshot)

        SectionCard("رمز الغرفة") {
            Text(
                text = snapshot.roomCode + "  ⧉",
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        clipboard.setText(AnnotatedString(snapshot.roomCode))
                    },
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (lan.isHost) {
                    "شارك هذا الرمز مع أصدقائك على الشبكة نفسها. " +
                        if (lan.localIps.isNotEmpty()) {
                            "عنوان هاتفك للإدخال اليدوي: ${lan.localIps.joinToString("، ")}"
                        } else {
                            ""
                        }
                } else {
                    "أنت في غرفة المضيف؛ انتظر بدء اللعبة بعد استعداد الجميع."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        SectionCard("اللاعبون (${snapshot.players.size} من ${GameEngine.MAX_PLAYERS})") {
            snapshot.players.forEach { player ->
                LanPlayerRow(player, snapshot)
                if (lan.isHost && !player.isHost && !player.connected) {
                    TextButton(
                        onClick = {
                            viewModel.lanAction(
                                LanClientMessage(type = "kick", targetId = player.id),
                            )
                        },
                    ) { Text("إخراج ${player.name} المنقطع من الردهة") }
                }
            }
            if (snapshot.players.size < GameEngine.MIN_PLAYERS) {
                Text(
                    text = "تحتاج اللعبة إلى لاعبين على الأقل.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (you != null) {
            PrimaryAction(
                text = if (you.ready) "أنا مستعد ✓ (اضغط للإلغاء)" else "أنا مستعد",
            ) {
                viewModel.lanAction(LanClientMessage(type = "ready", ready = !you.ready))
            }
        }
        if (lan.isHost) {
            PrimaryAction(
                text = "ابدأ اللعبة",
                enabled = allReady,
            ) { viewModel.lanAction(LanClientMessage(type = "start")) }
            if (!allReady) {
                Text(
                    text = "يُفعَّل زر البدء عند انضمام لاعبين على الأقل " +
                        "واستعداد الجميع واتصالهم.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Text(
                text = "المضيف يبدأ اللعبة عند استعداد الجميع.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        SecondaryAction(if (lan.isHost) "إغلاق الغرفة" else "مغادرة الغرفة") {
            confirmingExit = true
        }
    }

    if (confirmingExit) {
        ExitConfirmDialog(
            isHost = lan.isHost,
            onConfirm = {
                confirmingExit = false
                viewModel.lanLeaveOrClose()
            },
            onDismiss = { confirmingExit = false },
        )
    }
}

// ---------------------------------------------------------------------------
// اللعب المتزامن
// ---------------------------------------------------------------------------

@Composable
private fun LanGameScreen(viewModel: GameViewModel, lan: LanUiState, snapshot: LanSnapshot) {
    val you = snapshot.you
    var confirmingExit by remember { mutableStateOf(false) }
    var cardShown by remember(snapshot.roundNumber) { mutableStateOf(true) }
    var shownGuessSequence by remember { mutableStateOf(snapshot.guesses.size) }
    var shownQuestionSequence by remember(snapshot.roundNumber) { mutableStateOf(0) }
    val newGuess = snapshot.guesses.lastOrNull()
        ?.takeIf { it.sequence > shownGuessSequence }
    // سؤال وارد إليّ لم أره بعد: يُعرض في نافذة فوق كل شيء مع أزرار
    // الإجابة، فلا يضيع أسفل شاشة طويلة كما كان يحدث.
    val incomingQuestion = snapshot.pendingQuestion?.takeIf {
        it.targetId == snapshot.yourId && it.sequence > shownQuestionSequence
    }

    ScreenColumn {
        ScreenTitle(
            "🌐 غرفة ${snapshot.roomCode} — الجولة ${snapshot.roundNumber}",
            lan.status,
        )
        ConnectionStatusCard(lan, snapshot)

        val current = snapshot.players.firstOrNull { it.id == snapshot.currentTurnId }
        if (snapshot.lanPhase == LanPhase.IN_GAME && current != null) {
            SectionCard("الدور الآن") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PlayerAvatar(current.name, current.id)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (current.id == snapshot.yourId) {
                                "دورك أنت يا ${current.name}"
                            } else {
                                "دور ${current.name}"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (current.id == snapshot.yourId) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        Text(
                            text = stageText(snapshot),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AttemptsBalls(current.attemptsLeft)
                }
            }
        }

        // الفعل أولًا: طرح السؤال أو الإجابة عنه في أعلى الشاشة مباشرة،
        // قبل البطاقة السرية وقائمة اللاعبين والسجل.
        when (snapshot.lanPhase) {
            LanPhase.ROUND_FINISHED -> LanRoundEndSection(viewModel, lan, snapshot)
            LanPhase.IN_GAME -> LanTurnSection(viewModel, snapshot)
            LanPhase.LOBBY -> Unit
        }

        // بطاقتي السرية على هاتفي وحده.
        val myCard = you?.card?.toFootballer()
        if (myCard != null && snapshot.lanPhase == LanPhase.IN_GAME) {
            SectionCard("بطاقتك السرية — لا يراها غيرك") {
                if (cardShown) {
                    FootballerCard(myCard, viewModel.currentYear)
                } else {
                    Text(
                        text = "البطاقة مخفية. اضغط الإظهار عندما لا ينظر أحد إلى شاشتك.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SecondaryAction(if (cardShown) "إخفاء بطاقتي" else "إظهار بطاقتي") {
                    cardShown = !cardShown
                }
            }
        }

        SectionCard("اللاعبون") {
            snapshot.players.forEach { player -> LanPlayerRow(player, snapshot) }
        }

        LanHistoryCard(snapshot)

        SecondaryAction(if (lan.isHost) "إغلاق الغرفة وإنهاء الجلسة" else "مغادرة الغرفة") {
            confirmingExit = true
        }
    }

    if (incomingQuestion != null) {
        val askerName = snapshot.players
            .firstOrNull { it.id == incomingQuestion.askerId }?.name ?: "السائل"
        fun answerAndClose(answer: Answer) {
            shownQuestionSequence = incomingQuestion.sequence
            viewModel.lanAction(
                LanClientMessage(type = "answer", answer = answer.name),
            )
        }
        AlertDialog(
            onDismissRequest = { shownQuestionSequence = incomingQuestion.sequence },
            title = { Text("❓ سؤال من $askerName") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = incomingQuestion.textAr,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "أجب بحسب بطاقتك السرية.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrimaryAction("✓ نعم") { answerAndClose(Answer.YES) }
                    SecondaryAction("✕ لا") { answerAndClose(Answer.NO) }
                    SecondaryAction("؟ لست متأكدًا") { answerAndClose(Answer.NOT_SURE) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { shownQuestionSequence = incomingQuestion.sequence },
                ) { Text("أجب لاحقًا من الشاشة") }
            },
        )
    }

    if (confirmingExit) {
        ExitConfirmDialog(
            isHost = lan.isHost,
            onConfirm = {
                confirmingExit = false
                viewModel.lanLeaveOrClose()
            },
            onDismiss = { confirmingExit = false },
        )
    }

    if (newGuess != null) {
        val guesserName = snapshot.players.firstOrNull { it.id == newGuess.guesserId }?.name
            ?: "لاعب"
        val targetName = snapshot.players.firstOrNull { it.id == newGuess.targetId }?.name
            ?: "لاعب"
        AlertDialog(
            onDismissRequest = { shownGuessSequence = newGuess.sequence },
            title = { Text(if (newGuess.correct) "تخمين صحيح!" else "تخمين غير صحيح") },
            text = {
                Text(
                    if (newGuess.correct) {
                        "$guesserName خمّن بطاقة $targetName صح: ${newGuess.guessedName} " +
                            "(+${newGuess.pointsAwarded})."
                    } else {
                        "$guesserName خمّن أن بطاقة $targetName هي ${newGuess.guessedName}، " +
                            "وكان مخطئًا. تبقّى له ${newGuess.attemptsLeftAfter} من المحاولات."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { shownGuessSequence = newGuess.sequence }) {
                    Text("حسنًا")
                }
            },
        )
    }
}

private fun stageText(snapshot: LanSnapshot): String {
    val pending = snapshot.pendingQuestion
    return when (snapshot.stage) {
        TurnStage.ASKING.name -> "يختار لاعبًا ويطرح سؤالًا، أو يخمّن قبل السؤال"
        TurnStage.AWAITING_ANSWER.name -> {
            val targetName = snapshot.players
                .firstOrNull { it.id == pending?.targetId }?.name ?: "صاحب البطاقة"
            "بانتظار إجابة $targetName"
        }
        TurnStage.AFTER_ANSWER.name -> "سمع الإجابة؛ يمكنه التخمين ثم إنهاء دوره"
        else -> ""
    }
}

/** أفعال الدور بحسب موقع هذا الهاتف: سائل، مجيب، أو منتظر. */
@Composable
private fun LanTurnSection(viewModel: GameViewModel, snapshot: LanSnapshot) {
    val you = snapshot.you ?: return
    val pending = snapshot.pendingQuestion
    val lastQuestion = snapshot.questions.lastOrNull()
    val isMyTurn = snapshot.currentTurnId == snapshot.yourId
    val stage = snapshot.stage

    // أنا صاحب البطاقة المستهدفة والسؤال بانتظار إجابتي.
    if (stage == TurnStage.AWAITING_ANSWER.name && pending != null &&
        pending.targetId == snapshot.yourId
    ) {
        val askerName = snapshot.players.firstOrNull { it.id == pending.askerId }?.name
            ?: "السائل"
        SectionCard("سؤال إليك من $askerName") {
            Text(
                text = pending.textAr,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "أجب بحسب بطاقتك السرية أعلاه.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PrimaryAction("✓ نعم") {
                viewModel.lanAction(
                    LanClientMessage(type = "answer", answer = Answer.YES.name),
                )
            }
            SecondaryAction("✕ لا") {
                viewModel.lanAction(
                    LanClientMessage(type = "answer", answer = Answer.NO.name),
                )
            }
            SecondaryAction("؟ لست متأكدًا") {
                viewModel.lanAction(
                    LanClientMessage(type = "answer", answer = Answer.NOT_SURE.name),
                )
            }
        }
        return
    }

    // أجبتُ للتو ويمكنني التراجع إن ضغطت زرًا خاطئًا.
    if (stage == TurnStage.AFTER_ANSWER.name && lastQuestion != null &&
        lastQuestion.targetId == snapshot.yourId && lastQuestion.answer != null
    ) {
        SectionCard("إجابتك") {
            Text(
                text = "سُئلت: ${lastQuestion.textAr}\n" +
                    "أجبت: ${Answer.valueOf(lastQuestion.answer!!).labelAr}",
                style = MaterialTheme.typography.bodyLarge,
            )
            SecondaryAction("تراجع عن إجابتي (ضغطت زرًا خاطئًا)") {
                viewModel.lanAction(LanClientMessage(type = "undo"))
            }
        }
        return
    }

    if (!isMyTurn) {
        val currentName = snapshot.players
            .firstOrNull { it.id == snapshot.currentTurnId }?.name ?: "اللاعب الحالي"
        SectionCard("بانتظار الدور") {
            Text(
                text = when {
                    stage == TurnStage.AWAITING_ANSWER.name && pending != null -> {
                        val targetName = snapshot.players
                            .firstOrNull { it.id == pending.targetId }?.name ?: "صاحب البطاقة"
                        "$currentName سأل $targetName: ${pending.textAr}\n" +
                            "بانتظار إجابة $targetName..."
                    }
                    stage == TurnStage.AFTER_ANSWER.name && lastQuestion != null ->
                        "$currentName سمع الإجابة: ${lastQuestion.textAr} — " +
                            (lastQuestion.answer?.let { Answer.valueOf(it).labelAr } ?: "") +
                            "\nيمكنه التخمين ثم إنهاء دوره."
                    else -> "دور $currentName الآن؛ ستتحدث شاشتك تلقائيًا."
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }

    // دوري أنا.
    if (stage == TurnStage.AWAITING_ANSWER.name && pending != null) {
        val targetName = snapshot.players
            .firstOrNull { it.id == pending.targetId }?.name ?: "صاحب البطاقة"
        SectionCard("سؤالك بانتظار الإجابة") {
            Text(
                text = "سألت $targetName: ${pending.textAr}\nبانتظار إجابته على هاتفه...",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }

    val targets = snapshot.players.filter { it.id != snapshot.yourId && !it.cardRevealed }
    var selectedTargetId by remember(snapshot.roundNumber, snapshot.currentTurnId) {
        mutableStateOf<Int?>(targets.firstOrNull()?.id)
    }
    val target = targets.firstOrNull { it.id == selectedTargetId } ?: targets.firstOrNull()
    var mode by remember(snapshot.roundNumber, snapshot.currentTurnId) {
        mutableStateOf(LanTurnMode.QUESTION)
    }

    if (stage == TurnStage.AFTER_ANSWER.name && lastQuestion != null) {
        SectionCard("الإجابة التي سمعتها") {
            Text(
                text = "${lastQuestion.textAr}\nالإجابة: " +
                    (lastQuestion.answer?.let { Answer.valueOf(it).labelAr } ?: ""),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "يمكنك التخمين الآن، ثم إنهاء دورك.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    SectionCard("اختر اللاعب المستهدف") {
        if (targets.isEmpty()) {
            Text(
                text = "لا يوجد لاعب آخر بطاقته غير مكشوفة.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        targets.forEach { candidate ->
            val selected = candidate.id == target?.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Glass.fill
                        },
                    )
                    .clickable { selectedTargetId = candidate.id }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PlayerAvatar(candidate.name, candidate.id)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = candidate.name +
                            if (!candidate.connected) "  • منقطع" else "",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = "النقاط: ${candidate.score} • محاولاته: ${candidate.attemptsLeft}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Text(
                    text = if (selected) "مختار ✓" else "اختر",
                    fontWeight = FontWeight.Bold,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        }
        LanClueBoard(snapshot, target)
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(modifier = Modifier.weight(1f)) {
            if (stage == TurnStage.ASKING.name) {
                if (mode == LanTurnMode.QUESTION) {
                    PrimaryAction("❓ سؤال") { mode = LanTurnMode.QUESTION }
                } else {
                    SecondaryAction("❓ سؤال") { mode = LanTurnMode.QUESTION }
                }
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            if (mode == LanTurnMode.GUESS || stage != TurnStage.ASKING.name) {
                PrimaryAction("🎯 تخمين") { mode = LanTurnMode.GUESS }
            } else {
                SecondaryAction("🎯 تخمين") { mode = LanTurnMode.GUESS }
            }
        }
    }

    if (stage == TurnStage.ASKING.name && mode == LanTurnMode.QUESTION) {
        SectionCard("اطرح سؤالك") {
            if (target != null && !target.connected) {
                Text(
                    text = "${target.name} منقطع الآن؛ انتظر إعادة اتصاله قبل سؤاله.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                QuestionBuilder(
                    viewModel = viewModel,
                    targetName = target?.name,
                    askButtonText = "أرسل السؤال",
                    quickAsk = true,
                ) { question ->
                    target?.let { viewModel.lanAsk(it.id, question) }
                }
            }
        }
    } else {
        SectionCard("خمّن بطاقة ${target?.name ?: "الهدف"}") {
            LanGuessSection(viewModel, snapshot, target)
        }
    }

    if (stage == TurnStage.AFTER_ANSWER.name) {
        PrimaryAction("انتهى دوري ← اللاعب التالي") {
            viewModel.lanAction(LanClientMessage(type = "end_turn"))
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        text = "محاولات تخمينك المتبقية: ${you.attemptsLeft}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

private enum class LanTurnMode { QUESTION, GUESS }

/** لوحة أدلة عن بطاقة الهدف من سجل الجولة المتزامن. */
@Composable
private fun LanClueBoard(snapshot: LanSnapshot, target: LanPlayerView?) {
    if (target == null) return
    val answered = snapshot.questions.filter { it.targetId == target.id && it.answer != null }
    val wrongGuesses = snapshot.guesses.filter { it.targetId == target.id && !it.correct }
    if (answered.isEmpty() && wrongGuesses.isEmpty()) {
        Text(
            text = "لا أدلة بعد عن بطاقة ${target.name}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Text(
        text = "أدلة عن بطاقة ${target.name}:",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
    )
    answered.forEach { record ->
        val answer = record.answer?.let { Answer.valueOf(it) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = when (answer) {
                    Answer.YES -> "✓ نعم"
                    Answer.NO -> "✕ لا"
                    Answer.NOT_SURE -> "؟ غير مؤكد"
                    null -> ""
                },
                fontWeight = FontWeight.Bold,
                color = when (answer) {
                    Answer.YES -> MaterialTheme.colorScheme.primary
                    Answer.NO -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.secondary
                },
                modifier = Modifier.width(92.dp),
            )
            Text(
                text = record.textAr,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
        }
    }
    wrongGuesses.forEach { record ->
        Text(
            text = "✕ ليست بطاقته: ${record.guessedName}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** قسم تخمين الشبكة: بحث وإكمال تلقائي ثم تأكيد أخير قبل استهلاك محاولة. */
@Composable
private fun LanGuessSection(
    viewModel: GameViewModel,
    snapshot: LanSnapshot,
    target: LanPlayerView?,
) {
    val you = snapshot.you ?: return
    var query by remember(snapshot.roundNumber, snapshot.currentTurnId) { mutableStateOf("") }
    var selected by remember(snapshot.roundNumber, snapshot.currentTurnId) {
        mutableStateOf<Footballer?>(null)
    }
    var confirming by remember(snapshot.roundNumber, snapshot.currentTurnId) {
        mutableStateOf(false)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AttemptsBalls(you.attemptsLeft)
            Text(
                text = "محاولاتك المتبقية: ${you.attemptsLeft}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (you.attemptsLeft <= 0) {
            Text(
                text = "نفدت محاولات التخمين لديك في هذه الجولة، " +
                    "لكنك تستمر في طرح الأسئلة والإجابة عنها.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = { input ->
                query = input
                if (selected?.nameAr != input) selected = null
            },
            label = { Text("ابحث عن اسم اللاعب بالعربية أو الإنجليزية") },
            singleLine = true,
            enabled = you.attemptsLeft > 0 && target != null,
            modifier = Modifier.fillMaxWidth(),
        )
        // لا نقترح بطاقتك أنت ولا البطاقات المكشوفة؛ اللقطة لا تحمل
        // معرّفات البطاقات السرية للآخرين أصلًا.
        val excludedIds = snapshot.players.mapNotNull { it.card?.id }.toSet()
        val suggestions = if (query.isBlank() || selected != null) {
            emptyList()
        } else {
            viewModel.searchFootballers(query).filterNot { it.id in excludedIds }
        }
        suggestions.forEach { footballer ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Glass.fill)
                    .clickable {
                        selected = footballer
                        query = footballer.nameAr
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column {
                    Text(
                        text = footballer.nameAr,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${footballer.nameEn} • ${footballer.nationality} • " +
                            footballer.position.labelAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        val chosen = selected
        if (chosen != null && target != null) {
            Text(
                text = "ستخمّن أن بطاقة ${target.name} هي: ${chosen.nameAr} (${chosen.nameEn})",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        PrimaryAction(
            text = "🎯 تأكيد التخمين",
            enabled = chosen != null && target != null && you.attemptsLeft > 0,
        ) { confirming = true }

        if (confirming && chosen != null && target != null) {
            AlertDialog(
                onDismissRequest = { confirming = false },
                title = { Text("تأكيد التخمين") },
                text = {
                    Text(
                        "ستخمّن أن بطاقة ${target.name} هي ${chosen.nameAr} " +
                            "(${chosen.nameEn}). سيستهلك هذا محاولة من محاولاتك، " +
                            "وتبقى لك ${you.attemptsLeft - 1} بعدها. هل أنت متأكد؟",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirming = false
                        viewModel.lanAction(
                            LanClientMessage(
                                type = "guess",
                                targetId = target.id,
                                footballerId = chosen.id,
                            ),
                        )
                        query = ""
                        selected = null
                    }) { Text("نعم، خمّن") }
                },
                dismissButton = {
                    TextButton(onClick = { confirming = false }) { Text("تراجع") }
                },
            )
        }
    }
}

@Composable
private fun LanRoundEndSection(viewModel: GameViewModel, lan: LanUiState, snapshot: LanSnapshot) {
    val ranked = snapshot.players.sortedByDescending { it.score }
    SectionCard("انتهت الجولة ${snapshot.roundNumber}") {
        ranked.forEachIndexed { index, player ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayerAvatar(player.name, player.id)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${index + 1}. ${player.name}" +
                            if (player.id == snapshot.yourId) " (أنت)" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "بطاقته: ${player.card?.nameAr ?: "غير مكشوفة"} • " +
                            "نقاط الجولة: ${player.roundScore}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "${player.score} نقطة",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (lan.isHost) {
            PrimaryAction("ابدأ جولة جديدة") {
                viewModel.lanAction(LanClientMessage(type = "next_round"))
            }
        } else {
            Text(
                text = "المضيف يبدأ الجولة التالية؛ ستظهر بطاقتك الجديدة على هاتفك وحده.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// مكوّنات مشتركة لشاشات الشبكة
// ---------------------------------------------------------------------------

/** حالة الاتصال والتشخيص: الدور، إعادة الاتصال، والمنقطعون. */
@Composable
private fun ConnectionStatusCard(lan: LanUiState, snapshot: LanSnapshot) {
    val disconnected = snapshot.players.filter { !it.connected }
    val roleText = if (lan.isHost) {
        "أنت المضيف • رمز الغرفة ${snapshot.roomCode}" +
            if (lan.localIps.isNotEmpty()) {
                " • عنوانك: ${lan.localIps.joinToString("، ")}"
            } else {
                ""
            }
    } else {
        "متصل بالمضيف • رمز الغرفة ${snapshot.roomCode}"
    }
    CardLikeBox(
        borderColor = when {
            lan.reconnecting -> MaterialTheme.colorScheme.error
            disconnected.isNotEmpty() -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.primary
        },
    ) {
        Text(
            text = when {
                lan.reconnecting ->
                    "⚠️ انقطع الاتصال بالمضيف؛ جارٍ إعادة الاتصال تلقائيًا، " +
                        "ومقعدك وبطاقتك محفوظان."
                disconnected.isNotEmpty() ->
                    "⏳ منقطع الآن: ${disconnected.joinToString("، ") { it.name }}. " +
                        "مقاعدهم وبطاقاتهم محفوظة، وسيعودون تلقائيًا عند رجوع " +
                        "اتصالهم بالشبكة نفسها."
                else -> "✅ $roleText"
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        if (lan.reconnecting || disconnected.isNotEmpty()) {
            Text(
                text = roleText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CardLikeBox(borderColor: Color, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Glass.fill)
            .border(1.dp, borderColor.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

@Composable
private fun LanPlayerRow(player: LanPlayerView, snapshot: LanSnapshot) {
    val isCurrent = player.id == snapshot.currentTurnId &&
        snapshot.lanPhase == LanPhase.IN_GAME
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isCurrent) {
                    Glass.fill
                } else {
                    Color.Transparent
                },
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlayerAvatar(player.name, player.id)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = player.name +
                    (if (player.id == snapshot.yourId) " (أنت)" else "") +
                    (if (player.isHost) " • المضيف" else "") +
                    (if (isCurrent) " • دوره الآن" else ""),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = buildString {
                    append(if (player.connected) "متصل" else "منقطع — مقعده محفوظ")
                    if (snapshot.lanPhase == LanPhase.LOBBY) {
                        append(if (player.ready) " • مستعد ✓" else " • غير مستعد بعد")
                    } else {
                        append(
                            if (player.cardRevealed) {
                                " • كُشفت بطاقته: ${player.card?.nameAr ?: ""}"
                            } else {
                                " • بطاقته سرية"
                            },
                        )
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (player.connected) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
        if (snapshot.lanPhase != LanPhase.LOBBY) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AttemptsBalls(player.attemptsLeft)
                Text(
                    text = "نقاطه: ${player.score}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LanHistoryCard(snapshot: LanSnapshot) {
    if (snapshot.questions.isEmpty() && snapshot.guesses.isEmpty()) return
    fun nameOf(id: Int): String =
        snapshot.players.firstOrNull { it.id == id }?.name ?: "لاعب"
    SectionCard("سجل الجولة") {
        snapshot.questions.asReversed().forEach { record ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${nameOf(record.askerId)} سأل ${nameOf(record.targetId)}: " +
                        record.textAr,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = record.answer?.let { "الإجابة: ${Answer.valueOf(it).labelAr}" }
                        ?: "بانتظار الإجابة",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = when (record.answer) {
                        Answer.YES.name -> MaterialTheme.colorScheme.primary
                        Answer.NO.name -> MaterialTheme.colorScheme.error
                        Answer.NOT_SURE.name -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        snapshot.guesses.asReversed().forEach { record ->
            Text(
                text = "${nameOf(record.guesserId)} خمّن بطاقة ${nameOf(record.targetId)}: " +
                    "${record.guessedName} — " +
                    if (record.correct) {
                        "تخمين صحيح (+${record.pointsAwarded})"
                    } else {
                        "تخمين غير صحيح"
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = if (record.correct) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

/** تحذير قبل الخروج؛ خروج المضيف ينهي الغرفة للجميع. */
@Composable
private fun ExitConfirmDialog(
    isHost: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isHost) "إغلاق الغرفة؟" else "مغادرة الغرفة؟") },
        text = {
            Text(
                if (isHost) {
                    "أنت المضيف؛ إغلاق الغرفة ينهي الجلسة لجميع اللاعبين فورًا " +
                        "ولا يمكن استئنافها. هل أنت متأكد؟"
                } else {
                    "ستغادر الغرفة. إن كانت اللعبة جارية سيبقى مقعدك ظاهرًا " +
                        "منقطعًا عند الآخرين. هل أنت متأكد؟"
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(if (isHost) "نعم، أغلق الغرفة" else "نعم، غادر")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("تراجع") }
        },
    )
}
