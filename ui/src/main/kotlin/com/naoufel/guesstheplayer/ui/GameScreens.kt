package com.naoufel.guesstheplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naoufel.guesstheplayer.engine.Answer
import com.naoufel.guesstheplayer.engine.Foot
import com.naoufel.guesstheplayer.engine.Footballer
import com.naoufel.guesstheplayer.engine.GameEngine
import com.naoufel.guesstheplayer.engine.GameQuestion
import com.naoufel.guesstheplayer.engine.GameState
import com.naoufel.guesstheplayer.engine.Participant
import com.naoufel.guesstheplayer.engine.Position

/**
 * نقطة دخول واجهة اللعبة في وضع تمرير الهاتف بين اللاعبين.
 * تعرض الشاشة المناسبة لحالة [GameViewModel]، وتنبيهات الرسائل ونتائج التخمين.
 */
@Composable
fun GuessThePlayerApp(viewModel: GameViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmingExitGame by remember { mutableStateOf(false) }

    // زر الرجوع أثناء جولة على هاتف واحد يطلب تأكيدًا قبل إنهائها؛
    // شاشة LAN تعالج الرجوع بنفسها، والرئيسية تخرج كالمعتاد.
    BackHandler(
        enabled = state.screen != AppScreen.HOME && state.screen != AppScreen.LAN,
    ) {
        confirmingExitGame = true
    }

    when (state.screen) {
        AppScreen.HOME -> HomeScreen(viewModel, state)
        AppScreen.HAND_TO_REVEAL -> HandToRevealScreen(viewModel, state)
        AppScreen.REVEAL_CARD -> RevealCardScreen(viewModel, state)
        AppScreen.HAND_TO_TURN -> HandToTurnScreen(viewModel, state)
        AppScreen.TURN -> TurnScreen(viewModel, state)
        AppScreen.HAND_TO_ANSWER -> HandToAnswerScreen(viewModel, state)
        AppScreen.ANSWER -> AnswerScreen(viewModel, state)
        AppScreen.HAND_BACK_TO_ASKER -> HandBackToAskerScreen(viewModel, state)
        AppScreen.AFTER_ANSWER -> AfterAnswerScreen(viewModel, state)
        AppScreen.ROUND_END -> RoundEndScreen(viewModel, state)
        AppScreen.LAN -> LanScreen(viewModel)
    }

    if (confirmingExitGame) {
        AlertDialog(
            onDismissRequest = { confirmingExitGame = false },
            title = { Text("إنهاء اللعبة؟") },
            text = {
                Text(
                    "ستنتهي الجولة الحالية وتضيع نقاطها، وتعود إلى الشاشة " +
                        "الرئيسية. هل أنت متأكد؟",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingExitGame = false
                        viewModel.backHome()
                    },
                ) { Text("نعم، أنهِ اللعبة") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingExitGame = false }) { Text("تراجع") }
            },
        )
    }

    val message = state.message
    if (message != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearMessage,
            title = { Text("تنبيه") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::clearMessage) { Text("حسنًا") }
            },
        )
    } else {
        val guess = state.lastGuess
        if (guess != null) {
            val targetName = state.game?.players
                ?.firstOrNull { it.id == guess.targetId }?.name ?: "اللاعب المستهدف"
            val pointsText = when (guess.pointsAwarded) {
                1 -> "نقطة واحدة"
                2 -> "نقطتين"
                else -> "${guess.pointsAwarded} نقاط"
            }
            AlertDialog(
                onDismissRequest = viewModel::clearLastGuess,
                title = { Text(if (guess.correct) "تخمين صحيح!" else "تخمين غير صحيح") },
                text = {
                    Text(
                        if (guess.correct) {
                            "أحسنت! بطاقة $targetName هي فعلًا ${guess.guessedName}. " +
                                "حصلت على $pointsText، وتبقّى لك " +
                                "${guess.attemptsLeftAfter} من محاولات التخمين."
                        } else {
                            "${guess.guessedName} ليس اللاعب الصحيح لبطاقة $targetName. " +
                                "تبقّى لك ${guess.attemptsLeftAfter} من محاولات التخمين."
                        },
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::clearLastGuess) { Text("حسنًا") }
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// مكوّنات مشتركة
// ---------------------------------------------------------------------------

@Composable
internal fun ScreenColumn(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        content()
    }
}

@Composable
internal fun ScreenTitle(title: String, subtitle: String? = null) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** بطاقة زجاجية شفافة بحد مضيء وزوايا واسعة، بأسلوب Liquid Glass. */
@Composable
internal fun SectionCard(title: String, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Glass.fill)
            .border(1.dp, Glass.border, RoundedCornerShape(28.dp)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (title.isNotBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            content()
        }
    }
}

/** زر رئيسي زجاجي متدرج على هيئة كبسولة كبيرة سهلة اللمس. */
@Composable
internal fun PrimaryAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(50))
            .background(
                Brush.horizontalGradient(
                    listOf(colors.primary, Color(0xFF64D2FF)),
                ),
            )
            .border(1.dp, Glass.highlight, RoundedCornerShape(50))
            .clickable(enabled = enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onPrimary,
        )
    }
}

/** زر ثانوي زجاجي شفاف. */
@Composable
internal fun SecondaryAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(50))
            .background(Glass.fillStrong)
            .border(1.dp, Glass.border, RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** شريحة اختيار زجاجية بارتفاع لمس مريح. */
@Composable
internal fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .height(46.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.primary else Glass.fill)
            .border(
                width = 1.dp,
                color = if (selected) Glass.highlight else Glass.border,
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) colors.onPrimary else colors.onSurface,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** كرات محاولات التخمين المتبقية: كرة ممتلئة لكل محاولة متبقية وباهتة للمستخدمة. */
@Composable
internal fun AttemptsBalls(attemptsLeft: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(Participant.MAX_GUESS_ATTEMPTS) { index ->
            Text(
                text = "⚽",
                fontSize = 24.sp,
                modifier = Modifier.alpha(if (index < attemptsLeft) 1f else 0.22f),
            )
        }
    }
}

/** ألوان ثابتة لتمييز اللاعبين بسرعة في الإعداد والدور ولوحة النقاط. */
private val PlayerColors = listOf(
    Color(0xFF35C759),
    Color(0xFFF2C94C),
    Color(0xFF4DA3FF),
    Color(0xFFFF7A59),
    Color(0xFFB388FF),
    Color(0xFF2DD4BF),
)

/** دائرة ملونة تحمل أول حرف من اسم اللاعب، أو رقمه قبل كتابة الاسم. */
@Composable
internal fun PlayerAvatar(name: String, index: Int, modifier: Modifier = Modifier) {
    val color = PlayerColors[index.mod(PlayerColors.size)]
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().firstOrNull()?.toString() ?: "${index + 1}",
            color = Color(0xFF102018),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/**
 * شريط دور ثابت أعلى شاشات اللعب: لون اللاعب وحرفه واسمه ورقم الجولة،
 * حتى يعرف الجميع بلمحة لمن الدور الآن من دون قراءة الشاشة كلها.
 */
@Composable
private fun TurnBanner(game: GameState, stageText: String) {
    val current = game.currentPlayer
    val color = PlayerColors[current.id.mod(PlayerColors.size)]
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Glass.fillStrong)
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PlayerAvatar(current.name, current.id)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "دور ${current.name}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stageText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "الجولة ${game.roundNumber}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
            )
            AttemptsBalls(current.attemptsLeft)
        }
    }
}

@Composable
private fun MissingGame(viewModel: GameViewModel) {
    ScreenColumn {
        ScreenTitle("لا توجد جولة جارية", "ابدأ جولة جديدة من الشاشة الرئيسية.")
        PrimaryAction("العودة إلى الشاشة الرئيسية") { viewModel.backHome() }
    }
}

/** شاشة «مرّر الهاتف» التي تحمي البطاقات السرية بين الأدوار. */
@Composable
private fun HandPhoneScreen(
    playerName: String,
    instruction: String,
    buttonText: String,
    playerIndex: Int = 0,
    onReady: () -> Unit,
) {
    ScreenColumn {
        Spacer(Modifier.height(32.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("📱", fontSize = 56.sp)
            PlayerAvatar(playerName, playerIndex)
            Text(
                text = "مرّر الهاتف إلى",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = playerName,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = instruction,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Text(
            text = "🔒 السؤال والإجابة السابقان مخفيان في هذه الشاشة، " +
                "ولا تظهر أي بطاقة سرية قبل أن يؤكد صاحبها استلام الهاتف.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        PrimaryAction(buttonText, onClick = onReady)
    }
}

/** بطاقة لاعب كرة قدم بمعلوماتها الكاملة، من دون شعارات أو صور رسمية. */
@Composable
internal fun FootballerCard(footballer: Footballer, currentYear: Int) {
    val appear by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(450),
        label = "cardAppear",
    )
    val rows = mutableListOf<Pair<String, String>>()
    rows += "الجنسية" to footballer.nationality
    if (footballer.continent.isNotBlank()) rows += "القارة" to footballer.continent
    rows += "المركز" to footballer.position.labelAr
    rows += (if (footballer.retired) "النادي الأخير" else "النادي الحالي") to
        (footballer.currentClub ?: "غير معروف")
    if (footballer.formerClubs.isNotEmpty()) {
        rows += "أندية سابقة" to footballer.formerClubs.joinToString("، ")
    }
    if (footballer.leagues.isNotEmpty()) {
        rows += "الدوريات" to footballer.leagues.joinToString("، ")
    }
    rows += "سنة الولادة" to
        "${footballer.birthYear} (العمر التقريبي ${footballer.approximateAge(currentYear)} سنة)"
    rows += "القدم المفضلة" to footballer.foot.labelAr
    if (footballer.trophies.isNotEmpty()) {
        rows += "البطولات" to footballer.trophies.joinToString("، ")
    }
    rows += "الحالة" to if (footballer.retired) "معتزل" else "ما زال يلعب"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = appear
                scaleX = 0.96f + 0.04f * appear
                scaleY = 0.96f + 0.04f * appear
            },
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = Glass.fillStrong),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("⚽", fontSize = 36.sp)
                Text(
                    text = footballer.nameAr,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = footballer.nameEn,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            rows.forEach { (label, value) ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(118.dp),
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// الشاشة الرئيسية
// ---------------------------------------------------------------------------

@Composable
private fun HomeScreen(viewModel: GameViewModel, state: GameUiState) {
    ScreenColumn {
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("⚽", fontSize = 64.sp)
            Text(
                text = "خمّن اللاعب",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "لعبة جماعية لاثنين إلى ستة لاعبين: اسألوا، استنتجوا، وخمّنوا معًا.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        SectionCard("كيف تُلعب؟") {
            Text(
                "بطاقة سرية لكل لاعب • سؤال نعم/لا في دورك • " +
                    "ثلاث محاولات تخمين، والصحيح يمنح نقاطًا أكثر كلما بقيت محاولات.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        PrimaryAction("🌐 العب عبر LAN — كل لاعب على هاتفه") { viewModel.openLan() }

        SectionCard("على هاتف واحد — اللاعبون (${state.playerCount} من ${GameEngine.MAX_PLAYERS})") {
            for (index in 0 until state.playerCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PlayerAvatar(state.names.getOrElse(index) { "" }, index)
                    OutlinedTextField(
                        value = state.names.getOrElse(index) { "" },
                        onValueChange = { viewModel.setName(index, it) },
                        label = { Text("اسم اللاعب ${index + 1}") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.playerCount > GameEngine.MIN_PLAYERS) {
                        TextButton(onClick = { viewModel.removePlayer(index) }) {
                            Text("حذف")
                        }
                    }
                }
            }
            if (state.playerCount < GameEngine.MAX_PLAYERS) {
                SecondaryAction("+ إضافة لاعب") { viewModel.addPlayer() }
            } else {
                Text(
                    text = "وصلتم إلى الحد الأقصى: ستة لاعبين.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }

        val enteredNames = state.names.take(state.playerCount).map { it.trim() }
        val hasDuplicateNames = enteredNames.filter { it.isNotEmpty() }
            .map { it.lowercase() }.distinct().size !=
            enteredNames.count { it.isNotEmpty() }
        val namesReady = enteredNames.all { it.isNotBlank() } && !hasDuplicateNames
        PrimaryAction("ابدأ على هاتف واحد", enabled = namesReady) { viewModel.startGame() }
        if (!namesReady) {
            Text(
                text = if (hasDuplicateNames) {
                    "الأسماء مكررة؛ اجعل اسم كل لاعب مختلفًا حتى لا تختلط الأدوار."
                } else {
                    "اكتب أسماء جميع اللاعبين لبدء اللعب."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (hasDuplicateNames) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// كشف البطاقات في بداية الجولة
// ---------------------------------------------------------------------------

@Composable
private fun HandToRevealScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    val player = game?.players?.getOrNull(state.revealIndex)
    if (game == null || player == null) {
        MissingGame(viewModel)
        return
    }
    HandPhoneScreen(
        playerName = player.name,
        instruction = "سترى بطاقتك السرية في الجولة ${game.roundNumber}. " +
            "تأكد أن لا أحد ينظر إلى الشاشة غيرك.",
        buttonText = "أنا ${player.name}، أرني بطاقتي",
        playerIndex = player.id,
        onReady = viewModel::revealReady,
    )
}

@Composable
private fun RevealCardScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    val player = game?.players?.getOrNull(state.revealIndex)
    if (game == null || player == null) {
        MissingGame(viewModel)
        return
    }

    var flipped by remember(game.roundNumber, state.revealIndex) { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(durationMillis = 600),
    )
    val density = LocalDensity.current.density

    ScreenColumn {
        ScreenTitle(
            title = "بطاقة ${player.name}",
            subtitle = "احفظ معلومات بطاقتك جيدًا؛ ستجيب عن أسئلة الآخرين عنها.",
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { flipped = !flipped }
                .graphicsLayer {
                    rotationY = rotation
                    cameraDistance = 12f * density
                },
        ) {
            if (rotation <= 90f) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline,
                    ),
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("⚽", fontSize = 72.sp)
                            Text(
                                text = "بطاقتك السرية",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "اضغط على البطاقة لقلبها",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                // قلب المحتوى مرة ثانية حتى لا يظهر معكوسًا بعد دوران الحاوية.
                Box(modifier = Modifier.graphicsLayer { rotationY = 180f }) {
                    FootballerCard(player.card, viewModel.currentYear)
                }
            }
        }

        if (!flipped) {
            Text(
                text = "اقلب البطاقة أولًا، ثم أخفها قبل تمرير الهاتف.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        PrimaryAction("أخفيت بطاقتي، تابع", enabled = flipped) { viewModel.revealDone() }
    }
}

// ---------------------------------------------------------------------------
// الدور: السؤال والتخمين
// ---------------------------------------------------------------------------

@Composable
private fun HandToTurnScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    if (game == null) {
        MissingGame(viewModel)
        return
    }
    val current = game.currentPlayer
    HandPhoneScreen(
        playerName = current.name,
        instruction = "حان دورك في الجولة ${game.roundNumber}: " +
            "اطرح سؤالًا على لاعب آخر، أو خمّن بطاقته إن كنت واثقًا.",
        buttonText = "أنا ${current.name}، ابدأ دوري",
        playerIndex = current.id,
        onReady = viewModel::turnReady,
    )
}

@Composable
private fun PlayersStatusCard(game: GameState) {
    SectionCard("اللاعبون") {
        game.players.forEach { player ->
            val isCurrent = player.id == game.currentPlayer.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isCurrent) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            Color.Transparent
                        },
                    )
                    .border(
                        width = if (isCurrent) 1.dp else 0.dp,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayerAvatar(player.name, player.id)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = player.name + if (isCurrent) "  • دوره الآن" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Text(
                        text = if (player.cardRevealed) {
                            "كُشفت بطاقته: ${player.card.nameAr}"
                        } else {
                            "بطاقته ما زالت سرية"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
}

/** بطاقات كبيرة لاختيار اللاعب المستهدف باللمس، بدل شرائح صغيرة. */
@Composable
private fun TargetSelector(
    targets: List<Participant>,
    selectedId: Int?,
    onSelect: (Int) -> Unit,
) {
    if (targets.isEmpty()) {
        Text(
            text = "لا يوجد لاعب آخر بطاقته غير مكشوفة.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        targets.forEach { target ->
            val selected = target.id == selectedId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = RoundedCornerShape(16.dp),
                    )
                    .clickable { onSelect(target.id) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PlayerAvatar(target.name, target.id)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = target.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = "النقاط: ${target.score}  •  محاولاته المتبقية: ${target.attemptsLeft}",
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
    }
}

/**
 * لوحة أدلة عملية: كل ما عُرف عن بطاقة اللاعب المختار في مكان واحد،
 * حتى لا يضطر اللاعبون إلى تذكّر إجابات الجولة كلها أو البحث في السجل.
 */
@Composable
private fun ClueBoard(game: GameState, target: Participant?) {
    if (target == null) return
    val answered = game.questions.filter { it.targetId == target.id && it.answer != null }
    val wrongGuesses = game.guesses.filter { it.targetId == target.id && !it.correct }
    SectionCard("أدلة عن بطاقة ${target.name}") {
        if (answered.isEmpty() && wrongGuesses.isEmpty()) {
            Text(
                text = "لا أدلة بعد عن ${target.name}. اطرح أول سؤال لتبدأ الاستنتاج.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        answered.forEach { record ->
            val answer = record.answer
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
                    text = record.question.textAr,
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
}

/** فئات الأسئلة المنظمة المتاحة في منشئ الأسئلة. */
private enum class QuestionCategory(val labelAr: String) {
    NATIONALITY("الجنسية"),
    CONTINENT("القارة"),
    POSITION("المركز"),
    CURRENT_CLUB("النادي الحالي"),
    FORMER_CLUB("نادٍ سابق"),
    LEAGUE("الدوري"),
    AGE("العمر"),
    FOOT("القدم المفضلة"),
    TROPHY("بطولة فاز بها"),
    RETIRED("الاعتزال"),
    FREE_TEXT("سؤال حر"),
}

@Composable
internal fun QuestionBuilder(
    viewModel: GameViewModel,
    targetName: String?,
    askButtonText: String = "اطرح السؤال ومرّر الهاتف",
    quickAsk: Boolean = false,
    onAsk: (GameQuestion) -> Unit,
) {
    var category by remember { mutableStateOf(QuestionCategory.NATIONALITY) }
    var selectedValue by remember(category) { mutableStateOf<String?>(null) }
    var valueFilter by remember(category) { mutableStateOf("") }
    var selectedPosition by remember { mutableStateOf<Position?>(null) }
    var selectedFoot by remember { mutableStateOf<Foot?>(null) }
    var retiredValue by remember { mutableStateOf<Boolean?>(null) }
    var minAgeText by remember { mutableStateOf("20") }
    var maxAgeText by remember { mutableStateOf("30") }
    var freeText by remember { mutableStateOf("") }

    val listValues: List<String>? = when (category) {
        QuestionCategory.NATIONALITY -> viewModel.nationalities
        QuestionCategory.CONTINENT -> viewModel.continents
        QuestionCategory.CURRENT_CLUB, QuestionCategory.FORMER_CLUB -> viewModel.clubs
        QuestionCategory.LEAGUE -> viewModel.leagues
        QuestionCategory.TROPHY -> viewModel.trophies
        else -> null
    }

    val minAge = minAgeText.toIntOrNull()
    val maxAge = maxAgeText.toIntOrNull()
    val ageValid = minAge != null && maxAge != null &&
        minAge in 0..120 && maxAge in minAge..120

    val question: GameQuestion? = when (category) {
        QuestionCategory.NATIONALITY -> selectedValue?.let { GameQuestion.Nationality(it) }
        QuestionCategory.CONTINENT -> selectedValue?.let { GameQuestion.Continent(it) }
        QuestionCategory.CURRENT_CLUB -> selectedValue?.let { GameQuestion.CurrentClub(it) }
        QuestionCategory.FORMER_CLUB -> selectedValue?.let { GameQuestion.FormerClub(it) }
        QuestionCategory.LEAGUE -> selectedValue?.let { GameQuestion.League(it) }
        QuestionCategory.TROPHY -> selectedValue?.let { GameQuestion.Trophy(it) }
        QuestionCategory.POSITION -> selectedPosition?.let { GameQuestion.PositionIs(it) }
        QuestionCategory.FOOT -> selectedFoot?.let { GameQuestion.FootIs(it) }
        QuestionCategory.RETIRED -> retiredValue?.let { GameQuestion.Retired(it) }
        QuestionCategory.AGE ->
            if (ageValid && minAge != null && maxAge != null) {
                GameQuestion.AgeRange(minAge, maxAge)
            } else {
                null
            }
        QuestionCategory.FREE_TEXT ->
            if (freeText.isNotBlank()) GameQuestion.FreeText(freeText.trim()) else null
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // قوالب سريعة للأسئلة الأكثر استعمالًا: لمسة واحدة تجهّز السؤال،
        // ثم يبقى زر «اطرح السؤال» للتأكيد حتى لا يُرسل بالخطأ.
        Text(
            text = "أسئلة سريعة",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip("هل هو مهاجم؟", false) {
                if (quickAsk) onAsk(GameQuestion.PositionIs(Position.FORWARD)) else {
                    category = QuestionCategory.POSITION
                    selectedPosition = Position.FORWARD
                }
            }
            ChoiceChip("هل هو مدافع؟", false) {
                if (quickAsk) onAsk(GameQuestion.PositionIs(Position.DEFENDER)) else {
                    category = QuestionCategory.POSITION
                    selectedPosition = Position.DEFENDER
                }
            }
            ChoiceChip("هل اعتزل؟", false) {
                if (quickAsk) onAsk(GameQuestion.Retired(true)) else {
                    category = QuestionCategory.RETIRED
                    retiredValue = true
                }
            }
            ChoiceChip("هل ما زال يلعب؟", false) {
                if (quickAsk) onAsk(GameQuestion.Retired(false)) else {
                    category = QuestionCategory.RETIRED
                    retiredValue = false
                }
            }
            ChoiceChip("هل قدمه اليسرى؟", false) {
                if (quickAsk) onAsk(GameQuestion.FootIs(Foot.LEFT)) else {
                    category = QuestionCategory.FOOT
                    selectedFoot = Foot.LEFT
                }
            }
            ChoiceChip("هل عمره بين 20 و30؟", false) {
                if (quickAsk) onAsk(GameQuestion.AgeRange(20, 30)) else {
                    category = QuestionCategory.AGE
                    minAgeText = "20"
                    maxAgeText = "30"
                }
            }
        }
        // زر الإرسال في الأعلى أيضًا: كان أسفل قائمة قيم طويلة فلا يصل
        // إليه اللاعب، فيبدو أن السؤال لا يُرسل.
        if (question != null && targetName != null) {
            Text(
                text = "سؤالك إلى $targetName: ${question.textAr}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
            )
            PrimaryAction(text = askButtonText) { onAsk(question) }
        }
        Text(
            text = "اختر نوع السؤال",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuestionCategory.entries.forEach { item ->
                ChoiceChip(
                    text = item.labelAr,
                    selected = category == item,
                    onClick = { category = item },
                )
            }
        }

        if (listValues != null) {
            OutlinedTextField(
                value = valueFilter,
                onValueChange = { valueFilter = it },
                label = { Text("ابحث للتصفية") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (selectedValue != null) {
                Text(
                    text = "اخترت: $selectedValue",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            val filtered = listValues.filter {
                valueFilter.isBlank() || it.contains(valueFilter.trim(), ignoreCase = true)
            }
            if (filtered.isEmpty()) {
                Text(
                    text = "لا توجد قيم مطابقة لبحثك.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            filtered.take(8).forEach { value ->
                val selected = value == selectedValue
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .clickable { selectedValue = value }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = value,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (filtered.size > 8) {
                Text(
                    text = "اكتب في حقل البحث لتصفية القائمة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        when (category) {
            QuestionCategory.POSITION -> Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Position.entries.forEach { position ->
                    ChoiceChip(
                        text = position.labelAr,
                        selected = selectedPosition == position,
                        onClick = { selectedPosition = position },
                    )
                }
            }
            QuestionCategory.FOOT -> Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(Foot.LEFT, Foot.RIGHT, Foot.BOTH).forEach { foot ->
                    ChoiceChip(
                        text = foot.labelAr,
                        selected = selectedFoot == foot,
                        onClick = { selectedFoot = foot },
                    )
                }
            }
            QuestionCategory.RETIRED -> Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoiceChip(
                    text = "معتزل",
                    selected = retiredValue == true,
                    onClick = { retiredValue = true },
                )
                ChoiceChip(
                    text = "ما زال يلعب",
                    selected = retiredValue == false,
                    onClick = { retiredValue = false },
                )
            }
            QuestionCategory.AGE -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = minAgeText,
                        onValueChange = { input ->
                            minAgeText = input.filter { it.isDigit() }.take(3)
                        },
                        label = { Text("من عمر") },
                        singleLine = true,
                        isError = !ageValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxAgeText,
                        onValueChange = { input ->
                            maxAgeText = input.filter { it.isDigit() }.take(3)
                        },
                        label = { Text("إلى عمر") },
                        singleLine = true,
                        isError = !ageValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!ageValid) {
                    Text(
                        text = "أدخل نطاق عمر صحيحًا، بحيث لا يقل الحد الأعلى عن الحد الأدنى.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            QuestionCategory.FREE_TEXT -> OutlinedTextField(
                value = freeText,
                onValueChange = { freeText = it },
                label = { Text("اكتب سؤالك") },
                placeholder = { Text("سؤال جوابه نعم أو لا، مثل: هل لعب في كأس العالم؟") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            else -> Unit
        }

        if (question != null && targetName != null) {
            Text(
                text = "سؤالك إلى $targetName: ${question.textAr}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        PrimaryAction(
            text = askButtonText,
            enabled = question != null && targetName != null,
        ) {
            val built = question
            if (built != null) onAsk(built)
        }
    }
}

/** قسم التخمين: بحث بالعربية أو الإنجليزية مع إكمال تلقائي، ثم تأكيد. */
@Composable
private fun GuessSection(
    viewModel: GameViewModel,
    game: GameState,
    target: Participant?,
) {
    val current = game.currentPlayer
    var query by remember(game.roundNumber, current.id) { mutableStateOf("") }
    var selected by remember(game.roundNumber, current.id) {
        mutableStateOf<Footballer?>(null)
    }
    var confirmingGuess by remember(game.roundNumber, current.id) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AttemptsBalls(current.attemptsLeft)
            Text(
                text = "محاولاتك المتبقية: ${current.attemptsLeft}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (current.attemptsLeft <= 0) {
            Text(
                text = "نفدت محاولات التخمين لديك في هذه الجولة، " +
                    "لكنك تستمر في طرح الأسئلة والإجابة عنها.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (target == null) {
            Text(
                text = "لا يوجد هدف صالح للتخمين.",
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
            enabled = current.attemptsLeft > 0 && target != null,
            modifier = Modifier.fillMaxWidth(),
        )

        // لا نقترح بطاقتك أنت ولا البطاقات المكشوفة أصلًا.
        val excludedIds = game.players
            .filter { it.cardRevealed || it.id == current.id }
            .map { it.card.id }
            .toSet()
        val suggestions = if (query.isBlank() || selected != null) {
            emptyList()
        } else {
            viewModel.searchFootballers(query).filterNot { it.id in excludedIds }
        }
        if (query.isNotBlank() && selected == null && suggestions.isEmpty()) {
            Text(
                text = "لا توجد اقتراحات مطابقة؛ جرّب كتابة جزء آخر من الاسم.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        suggestions.forEach { footballer ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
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
            enabled = chosen != null && target != null && current.attemptsLeft > 0,
        ) {
            confirmingGuess = true
        }

        // تأكيد أخير قبل استهلاك محاولة، حتى لا تضيع محاولة بلمسة خاطئة.
        if (confirmingGuess && chosen != null && target != null) {
            AlertDialog(
                onDismissRequest = { confirmingGuess = false },
                title = { Text("تأكيد التخمين") },
                text = {
                    Text(
                        "ستخمّن أن بطاقة ${target.name} هي ${chosen.nameAr} " +
                            "(${chosen.nameEn}). سيستهلك هذا محاولة من محاولاتك " +
                            "الثلاث، وتبقى لك ${current.attemptsLeft - 1} بعدها. " +
                            "هل أنت متأكد؟",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmingGuess = false
                        viewModel.guess(target.id, chosen)
                        query = ""
                        selected = null
                    }) { Text("نعم، خمّن") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmingGuess = false }) { Text("تراجع") }
                },
            )
        }
    }
}

@Composable
private fun HistoryCard(game: GameState) {
    if (game.questions.isEmpty() && game.guesses.isEmpty()) return
    fun nameOf(id: Int): String =
        game.players.firstOrNull { it.id == id }?.name ?: "لاعب"

    SectionCard("سجل الجولة") {
        game.questions.asReversed().forEach { record ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${nameOf(record.askerId)} سأل ${nameOf(record.targetId)}: " +
                        record.question.textAr,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = record.answer?.let { "الإجابة: ${it.labelAr}" }
                        ?: "بانتظار الإجابة",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = when (record.answer) {
                        Answer.YES -> MaterialTheme.colorScheme.primary
                        Answer.NO -> MaterialTheme.colorScheme.error
                        Answer.NOT_SURE -> MaterialTheme.colorScheme.secondary
                        null -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        game.guesses.asReversed().forEach { record ->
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

private enum class TurnMode { QUESTION, GUESS }

@Composable
private fun TurnScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    if (game == null) {
        MissingGame(viewModel)
        return
    }
    val current = game.currentPlayer
    val targets = game.validTargetsFor(current.id)
    var selectedTargetId by remember(game.roundNumber, current.id) {
        mutableStateOf<Int?>(targets.firstOrNull()?.id)
    }
    val target = targets.firstOrNull { it.id == selectedTargetId } ?: targets.firstOrNull()
    var mode by remember(game.roundNumber, current.id) { mutableStateOf(TurnMode.QUESTION) }

    ScreenColumn {
        TurnBanner(
            game,
            "اطرح سؤالًا واحدًا، أو خمّن بطاقة لاعب آخر قبل السؤال إن كنت واثقًا. " +
                "محاولات التخمين المتبقية: ${current.attemptsLeft}",
        )

        PlayersStatusCard(game)

        Text(
            text = "١ اختر لاعبًا  ←  ٢ اسأل أو خمّن",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        SectionCard("١) اختر اللاعب المستهدف") {
            TargetSelector(targets, target?.id) { selectedTargetId = it }
        }

        ClueBoard(game, target)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { mode = TurnMode.QUESTION },
                modifier = Modifier.weight(1f).height(56.dp),
                colors = if (mode == TurnMode.QUESTION) {
                    ButtonDefaults.buttonColors()
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            ) {
                Text("❓ اطرح سؤالًا", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { mode = TurnMode.GUESS },
                modifier = Modifier.weight(1f).height(56.dp),
                colors = if (mode == TurnMode.GUESS) {
                    ButtonDefaults.buttonColors()
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            ) {
                Text("🎯 خمّن البطاقة", fontWeight = FontWeight.Bold)
            }
        }

        when (mode) {
            TurnMode.QUESTION -> SectionCard("منشئ السؤال") {
                QuestionBuilder(viewModel, target?.name) { question ->
                    val askTarget = target
                    if (askTarget != null) viewModel.askQuestion(askTarget.id, question)
                }
            }
            TurnMode.GUESS -> SectionCard("التخمين") {
                GuessSection(viewModel, game, target)
            }
        }

        HistoryCard(game)
    }
}

// ---------------------------------------------------------------------------
// الإجابة عن السؤال
// ---------------------------------------------------------------------------

@Composable
private fun HandToAnswerScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    val pending = game?.pendingQuestion
    if (game == null || pending == null) {
        MissingGame(viewModel)
        return
    }
    val asker = game.players.firstOrNull { it.id == pending.askerId }
    val target = game.players.firstOrNull { it.id == pending.targetId }
    if (target == null) {
        MissingGame(viewModel)
        return
    }
    HandPhoneScreen(
        playerName = target.name,
        instruction = "طرح عليك ${asker?.name ?: "أحد اللاعبين"} سؤالًا عن بطاقتك السرية، " +
            "وعليك الإجابة عنه بنفسك.",
        buttonText = "أنا ${target.name}، أرني السؤال",
        playerIndex = target.id,
        onReady = viewModel::answerReady,
    )
}

@Composable
private fun AnswerScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    val pending = game?.pendingQuestion
    if (game == null || pending == null) {
        MissingGame(viewModel)
        return
    }
    val asker = game.players.firstOrNull { it.id == pending.askerId }
    val target = game.players.firstOrNull { it.id == pending.targetId }
    if (target == null) {
        MissingGame(viewModel)
        return
    }
    var showCard by remember(pending.sequence) { mutableStateOf(false) }

    ScreenColumn {
        ScreenTitle(
            title = "سؤال إلى ${target.name}",
            subtitle = "سألك ${asker?.name ?: "أحد اللاعبين"} عن بطاقتك السرية. " +
                "أجب بصدق: نعم، أو لا، أو لست متأكدًا.",
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Text(
                text = pending.question.textAr,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            )
        }

        SecondaryAction(if (showCard) "أخفِ بطاقتي" else "اعرض بطاقتي للتأكد") {
            showCard = !showCard
        }
        if (showCard) {
            FootballerCard(target.card, viewModel.currentYear)
            Text(
                text = "تأكد أن لا أحد غيرك يرى بطاقتك.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }

        // أزرار إجابة كبيرة بلمسة واحدة، مع تذكير بأن التراجع ممكن قبل إنهاء الدور.
        Button(
            onClick = { viewModel.answerQuestion(Answer.YES) },
            modifier = Modifier.fillMaxWidth().height(68.dp),
        ) {
            Text(
                "✓ نعم",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        OutlinedButton(
            onClick = { viewModel.answerQuestion(Answer.NO) },
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp),
        ) {
            Text(
                "✕ لا",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        OutlinedButton(
            onClick = { viewModel.answerQuestion(Answer.NOT_SURE) },
            modifier = Modifier.fillMaxWidth().height(68.dp),
        ) {
            Text(
                "؟ لست متأكدًا",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = "ضغطت زرًا خاطئًا؟ يمكن التراجع عن الإجابة من شاشة السائل " +
                "قبل أن ينهي دوره، وسيعود الهاتف إليك لتجيب من جديد.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun HandBackToAskerScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    val lastQuestion = game?.questions?.lastOrNull()
    if (game == null || lastQuestion == null) {
        MissingGame(viewModel)
        return
    }
    val asker = game.players.firstOrNull { it.id == lastQuestion.askerId }
    if (asker == null) {
        MissingGame(viewModel)
        return
    }
    HandPhoneScreen(
        playerName = asker.name,
        instruction = "وصلت الإجابة عن سؤالك. يمكنك الآن تخمين البطاقة " +
            "إن أصبحت واثقًا، أو إنهاء دورك.",
        buttonText = "أنا ${asker.name}، أرني الإجابة",
        playerIndex = asker.id,
        onReady = viewModel::askerReady,
    )
}

@Composable
private fun AfterAnswerScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    val lastQuestion = game?.questions?.lastOrNull()
    if (game == null || lastQuestion == null || lastQuestion.answer == null) {
        MissingGame(viewModel)
        return
    }
    val current = game.currentPlayer
    val answer = lastQuestion.answer
    val targets = game.validTargetsFor(current.id)
    var selectedTargetId by remember(game.roundNumber, lastQuestion.sequence) {
        mutableStateOf<Int?>(lastQuestion.targetId)
    }
    val target = targets.firstOrNull { it.id == selectedTargetId } ?: targets.firstOrNull()

    ScreenColumn {
        TurnBanner(
            game,
            "وصلت الإجابة. خمّن البطاقة الآن إن كنت واثقًا، " +
                "أو اضغط «انتهى دوري» لينتقل اللعب إلى غيرك.",
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = lastQuestion.question.textAr,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "الإجابة: ${answer?.labelAr ?: ""}",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = when (answer) {
                        Answer.YES -> MaterialTheme.colorScheme.primary
                        Answer.NO -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.secondary
                    },
                    textAlign = TextAlign.Center,
                )
            }
        }

        SectionCard("اختر اللاعب المستهدف للتخمين") {
            TargetSelector(targets, target?.id) { selectedTargetId = it }
        }
        ClueBoard(game, target)
        SectionCard("التخمين") {
            GuessSection(viewModel, game, target)
        }

        PrimaryAction("انتهى دوري ← مرّر الهاتف") { viewModel.endTurn() }
        SecondaryAction("↩ ضغط المجيب زرًا خاطئًا؟ تراجع عن الإجابة") {
            viewModel.undoAnswer()
        }
        HistoryCard(game)
    }
}

// ---------------------------------------------------------------------------
// نهاية الجولة
// ---------------------------------------------------------------------------

@Composable
private fun RoundEndScreen(viewModel: GameViewModel, state: GameUiState) {
    val game = state.game
    if (game == null) {
        MissingGame(viewModel)
        return
    }
    val ranked = game.players.sortedWith(
        compareByDescending<Participant> { it.roundScore }.thenByDescending { it.score },
    )
    val bestRoundScore = game.players.maxOf { it.roundScore }
    val leaders = game.players.filter { it.roundScore == bestRoundScore }

    ScreenColumn {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("🏆", fontSize = 56.sp)
            Text(
                text = "انتهت الجولة ${game.roundNumber}",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (bestRoundScore > 0) {
                    "الأعلى نقاطًا في هذه الجولة: " +
                        leaders.joinToString("، ") { it.name } +
                        " ($bestRoundScore)"
                } else {
                    "لم يحصل أحد على نقاط في هذه الجولة."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center,
            )
        }

        SectionCard("النقاط") {
            ranked.forEachIndexed { index, player ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${index + 1}.",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = player.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "بطاقته: ${player.card.nameAr}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "الجولة: ${player.roundScore}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "المجموع: ${player.score}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (index < ranked.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }

        Text(
            text = "البطاقات المكشوفة",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        game.players.forEach { player ->
            Text(
                text = "بطاقة ${player.name}" +
                    if (player.cardRevealed) "" else " (لم تُكشف أثناء اللعب)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
            )
            FootballerCard(player.card, viewModel.currentYear)
        }

        PrimaryAction("ابدأ جولة جديدة") { viewModel.startNextRound() }
        SecondaryAction("العودة إلى الشاشة الرئيسية") { viewModel.backHome() }
        HistoryCard(game)
    }
}
