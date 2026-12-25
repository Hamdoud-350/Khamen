package com.naoufel.guesstheplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.naoufel.guesstheplayer.data.PlayerRepository
import com.naoufel.guesstheplayer.engine.Footballer
import com.naoufel.guesstheplayer.ui.GameViewModel
import com.naoufel.guesstheplayer.ui.GameViewModelFactory
import com.naoufel.guesstheplayer.ui.GuessThePlayerApp
import com.naoufel.guesstheplayer.ui.GuessThePlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** حالة تحميل مجموعة بطاقات اللاعبين من ملف البيانات. */
private sealed interface DeckLoadState {
    data object Loading : DeckLoadState
    data class Error(val message: String) : DeckLoadState
    data class Ready(val deck: List<Footballer>) : DeckLoadState
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GuessThePlayerTheme {
                var loadAttempt by remember { mutableIntStateOf(0) }
                val loadState by produceState<DeckLoadState>(
                    initialValue = DeckLoadState.Loading,
                    loadAttempt,
                ) {
                    value = DeckLoadState.Loading
                    value = try {
                        val deck = withContext(Dispatchers.IO) {
                            PlayerRepository(this@MainActivity.applicationContext)
                                .loadFootballers()
                        }
                        if (deck.size < 2) {
                            DeckLoadState.Error("مجموعة بطاقات اللاعبين أصغر من أن تبدأ بها لعبة.")
                        } else {
                            DeckLoadState.Ready(deck)
                        }
                    } catch (error: Exception) {
                        DeckLoadState.Error(
                            error.message ?: "حدث خطأ غير متوقع أثناء قراءة ملف اللاعبين.",
                        )
                    }
                }

                when (val current = loadState) {
                    DeckLoadState.Loading -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = "جارٍ تحميل بطاقات اللاعبين...",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }

                    is DeckLoadState.Error -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = "تعذر تحميل بطاقات اللاعبين",
                                style = MaterialTheme.typography.headlineSmall,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = current.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Button(onClick = { loadAttempt++ }) {
                                Text("حاول مرة أخرى")
                            }
                        }
                    }

                    is DeckLoadState.Ready -> {
                        val viewModel: GameViewModel = viewModel(
                            factory = GameViewModelFactory(current.deck, applicationContext),
                        )
                        GuessThePlayerApp(viewModel)
                    }
                }
            }
        }
    }
}
