package com.naoufel.guesstheplayer.data

import android.content.Context
import com.naoufel.guesstheplayer.engine.Footballer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * مستودع اللاعبين: يقرأ ملف players.json من أصول التطبيق (assets).
 *
 * القراءة متزامنة؛ على المستدعي تشغيلها خارج الخيط الرئيسي عند الحاجة
 * (تفعل واجهة التطبيق ذلك عبر produceState مع Dispatchers.IO).
 */
class PlayerRepository(private val context: Context) {

    /** يحمّل كل اللاعبين من assets/players.json ويحوّلهم إلى بطاقات محرك. */
    fun loadFootballers(): List<Footballer> {
        val jsonText = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        return parseFootballers(jsonText)
    }

    /** يحمّل النماذج الخام كما هي في الملف، بما فيها علم التحقق. */
    fun loadPlayers(): List<Player> {
        val jsonText = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        return parsePlayers(jsonText)
    }

    companion object {
        const val ASSET_NAME: String = "players.json"

        private val json = Json {
            ignoreUnknownKeys = true
        }

        /** غلاف ملف البيانات: قسم meta للتوثيق وقائمة players. */
        @Serializable
        private data class PlayersFile(val players: List<Player>)

        /**
         * يحلّل نص JSON إلى نماذج لاعبين، ويتحقق من عدم تكرار المعرّفات.
         * يقبل صيغة الغلاف {meta, players} أو قائمة مباشرة.
         */
        fun parsePlayers(jsonText: String): List<Player> {
            val players = if (jsonText.trimStart().startsWith("{")) {
                json.decodeFromString(PlayersFile.serializer(), jsonText).players
            } else {
                json.decodeFromString(ListSerializer(Player.serializer()), jsonText)
            }
            require(players.isNotEmpty()) { "ملف اللاعبين فارغ" }
            require(players.distinctBy { it.id }.size == players.size) {
                "توجد معرّفات مكررة في ملف اللاعبين"
            }
            return players
        }

        /** يحلّل نص JSON مباشرة إلى بطاقات محرك جاهزة للعب. */
        fun parseFootballers(jsonText: String): List<Footballer> =
            parsePlayers(jsonText).map { it.toFootballer() }
    }
}
