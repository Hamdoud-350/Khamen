package com.naoufel.guesstheplayer.ui

import android.content.Context
import android.net.wifi.WifiManager
import com.naoufel.guesstheplayer.engine.Footballer
import com.naoufel.guesstheplayer.engine.LanClientMessage
import com.naoufel.guesstheplayer.engine.LanCodec
import com.naoufel.guesstheplayer.engine.LanRoom
import com.naoufel.guesstheplayer.engine.LanServerMessage
import com.naoufel.guesstheplayer.engine.LanSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/** منافذ اللعب عبر الشبكة المحلية. */
object LanPorts {
    const val TCP: Int = 47821
    const val UDP_DISCOVERY: Int = 47822
    private const val BEACON_PREFIX = "GTP1"

    fun beacon(code: String, hostName: String): String =
        "$BEACON_PREFIX|$code|${hostName.replace('|', ' ')}|$TCP"

    fun parseBeacon(text: String, fromIp: String): DiscoveredRoom? {
        val parts = text.trim().split("|")
        if (parts.size != 4 || parts[0] != BEACON_PREFIX) return null
        val port = parts[3].toIntOrNull() ?: return null
        return DiscoveredRoom(
            hostName = parts[2],
            code = parts[1],
            ip = fromIp,
            port = port,
            lastSeenMillis = System.currentTimeMillis(),
        )
    }
}

/** غرفة اكتُشفت عبر بث UDP على الشبكة نفسها. */
data class DiscoveredRoom(
    val hostName: String,
    val code: String,
    val ip: String,
    val port: Int,
    val lastSeenMillis: Long,
)

enum class LanMode { NONE, HOST, CLIENT }

/** حالة واجهة الشبكة المحلية كما تعرضها الشاشات. */
data class LanUiState(
    val mode: LanMode = LanMode.NONE,
    val myName: String = "",
    val snapshot: LanSnapshot? = null,
    val roomCode: String = "",
    val localIps: List<String> = emptyList(),
    val discovered: List<DiscoveredRoom> = emptyList(),
    val discovering: Boolean = false,
    val connecting: Boolean = false,
    val reconnecting: Boolean = false,
    val status: String? = null,
    val error: String? = null,
    val closedMessage: String? = null,
) {
    val inRoom: Boolean get() = snapshot != null
    val isHost: Boolean get() = mode == LanMode.HOST
}

/**
 * جلسة شبكة محلية واحدة: إما مضيف يستضيف الغرفة على هاتفه، أو عميل ينضم
 * إلى مضيف آخر على شبكة Wi-Fi نفسها أو عبر نقطة اتصال أحد الهاتفين.
 *
 * - المضيف: خادم TCP + بث اكتشاف UDP كل ثانية + نبضات ping لكشف الانقطاع.
 * - العميل: اتصال TCP + ping دوري + إعادة اتصال تلقائية بالرمز السري
 *   لمدة دقيقة عند أي انقطاع غير مقصود، فيعود اللاعب إلى مقعده وبطاقته.
 * - كل رسالة سطر JSON واحد؛ اللقطات مخصصة لكل مستلم ولا تكشف بطاقات
 *   الآخرين السرية (انظر LanRoom في وحدة المحرك).
 */
class LanSession(
    private val deck: List<Footballer>,
    private val appContext: Context?,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = appContext?.getSharedPreferences("lan", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        LanUiState(myName = prefs?.getString("last_name", "") ?: ""),
    )
    val state: StateFlow<LanUiState> = _state.asStateFlow()

    // --- حالة المضيف ---
    private var room: LanRoom? = null
    private var hostToken: String = ""
    private var serverSocket: ServerSocket? = null
    private var beaconSocket: DatagramSocket? = null
    private val clientConns = ConcurrentHashMap<String, ClientConn>()
    private val roomLock = Any()
    private val broadcastLock = Any()

    // --- حالة العميل ---
    private var clientSocket: Socket? = null
    private var clientWriter: BufferedWriter? = null
    private val clientWriteLock = Any()
    private var myToken: String = ""
    private var lastHostIp: String = ""
    private var lastHostPort: Int = LanPorts.TCP
    private var lastRoomCode: String = ""
    @Volatile private var intentionalClose = false

    /** أفعال عميل لم تصل بعد (انقطاع لحظي)؛ تُعاد بعد إعادة الاتصال،
     * ومعرّف الفعل يمنع المضيف من تنفيذها مرتين. */
    private val pendingClientActions = java.util.concurrent.ConcurrentLinkedQueue<LanClientMessage>()

    // --- الاكتشاف ---
    private var discoverySocket: DatagramSocket? = null
    private var discoveryJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private class ClientConn(
        val socket: Socket,
        val writer: BufferedWriter,
    ) {
        private val writeLock = Any()
        fun send(message: LanServerMessage) {
            synchronized(writeLock) {
                writer.write(LanCodec.encodeServer(message))
                writer.newLine()
                writer.flush()
            }
        }
    }

    // ------------------------------------------------------------------
    // المضيف
    // ------------------------------------------------------------------

    fun startHosting(name: String) {
        if (_state.value.mode != LanMode.NONE) return
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            showError("اكتب اسمك أولًا")
            return
        }
        intentionalClose = false
        prefs?.edit()?.putString("last_name", cleanName)?.apply()
        _state.update {
            it.copy(
                mode = LanMode.HOST,
                myName = cleanName,
                connecting = true,
                error = null,
                closedMessage = null,
                status = "جارٍ إنشاء الغرفة...",
            )
        }
        scope.launch {
            try {
                val code = LanRoom.generateRoomCode()
                val newRoom = LanRoom(code, deck)
                val hostSeat = newRoom.createHost(cleanName)
                val server = ServerSocket().apply {
                    reuseAddress = true
                    bind(java.net.InetSocketAddress(LanPorts.TCP))
                }
                synchronized(roomLock) {
                    room = newRoom
                    hostToken = hostSeat.token
                    serverSocket = server
                }
                acquireMulticastLock()
                _state.update {
                    it.copy(
                        connecting = false,
                        roomCode = code,
                        localIps = localIpv4Addresses(),
                        snapshot = newRoom.snapshotFor(hostSeat.token),
                        status = "الغرفة جاهزة؛ شارك رمزها مع أصدقائك",
                    )
                }
                launch { beaconLoop(code, cleanName) }
                acceptLoop(server)
            } catch (error: Exception) {
                if (!intentionalClose) {
                    showError(
                        "تعذر إنشاء الغرفة: ${error.message ?: "خطأ في الشبكة"}. " +
                            "تأكد أن هاتفك متصل بشبكة Wi-Fi أو أن نقطة الاتصال مفعّلة.",
                    )
                }
                resetToNone(keepError = true)
            }
        }
    }

    private suspend fun acceptLoop(server: ServerSocket) {
        while (scope.isActive && !server.isClosed) {
            val socket = try {
                withContext(Dispatchers.IO) { server.accept() }
            } catch (error: Exception) {
                break // أُغلق الخادم (إغلاق الغرفة) أو خطأ شبكة
            }
            scope.launch { handleClient(socket) }
        }
    }

    private fun handleClient(socket: Socket) {
        var token: String? = null
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = READ_TIMEOUT_MS
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            val conn = ClientConn(socket, writer)

            val firstLine = reader.readLine() ?: return
            val join = LanCodec.decodeClient(firstLine)
            require(join.type == "join") { "أول رسالة يجب أن تكون انضمامًا" }

            val seat = synchronized(roomLock) {
                val currentRoom = room ?: throw IllegalStateException("أُغلقت الغرفة")
                currentRoom.join(join.name, join.code, join.token)
            }
            token = seat.token
            // اتصال قديم بالرمز نفسه (إعادة اتصال) يُستبدل بالجديد.
            clientConns.put(seat.token, conn)?.let { old ->
                runCatching { old.socket.close() }
            }
            conn.send(
                LanServerMessage(
                    type = "welcome",
                    snapshot = synchronized(roomLock) { room!!.snapshotFor(seat.token) },
                    playerId = seat.id,
                    token = seat.token,
                    roomCode = room!!.roomCode,
                ),
            )
            broadcastSnapshots()
            scope.launch { hostPingLoop(seat.token, conn) }

            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val message = runCatching { LanCodec.decodeClient(line) }.getOrNull() ?: continue
                when (message.type) {
                    "ping" -> conn.send(LanServerMessage(type = "pong"))
                    "pong" -> Unit
                    else -> applyClientAction(seat.token, message, conn)
                }
            }
        } catch (error: Exception) {
            // انضمام مرفوض أو انقطاع: نرسل السبب إن أمكن ثم نغلق.
            if (token == null) {
                runCatching {
                    val writer = BufferedWriter(
                        OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8),
                    )
                    writer.write(
                        LanCodec.encodeServer(
                            LanServerMessage(
                                type = "error",
                                error = error.message ?: "تعذر الانضمام إلى الغرفة",
                            ),
                        ),
                    )
                    writer.newLine()
                    writer.flush()
                }
            }
        } finally {
            val seatToken = token
            if (seatToken != null) {
                // لا نعلّم اللاعب منقطعًا إذا كان اتصال أحدث بالرمز نفسه حيًّا.
                val current = clientConns[seatToken]
                if (current?.socket === socket) {
                    clientConns.remove(seatToken)
                    synchronized(roomLock) { room?.disconnect(seatToken) }
                    broadcastSnapshots()
                }
            }
            runCatching { socket.close() }
        }
    }

    private fun applyClientAction(token: String, message: LanClientMessage, conn: ClientConn) {
        try {
            synchronized(roomLock) {
                val currentRoom = room ?: throw IllegalStateException("أُغلقت الغرفة")
                if (!currentRoom.isActionProcessed(token, message.actionId)) {
                    when (message.type) {
                        "ready" -> currentRoom.setReady(token, message.ready)
                        "start" -> currentRoom.start(token)
                        "ask" -> currentRoom.ask(
                            token,
                            message.targetId,
                            LanCodec.decodeQuestion(message.questionType, message.questionValue),
                        )
                        "answer" -> currentRoom.answer(
                            token,
                            com.naoufel.guesstheplayer.engine.Answer.valueOf(message.answer),
                        )
                        "undo" -> currentRoom.undoAnswer(token)
                        "guess" -> currentRoom.guess(token, message.targetId, message.footballerId)
                        "end_turn" -> currentRoom.endTurn(token)
                        "next_round" -> currentRoom.startNextRound(token)
                        "leave" -> currentRoom.leave(token)
                        "kick" -> currentRoom.kickDisconnected(token, message.targetId)
                        else -> throw IllegalArgumentException("فعل غير معروف: ${message.type}")
                    }
                    // التسجيل بعد نجاح التنفيذ فقط: فعل مرفوض لا يحرق معرّفه،
                    // فتنجح إعادة إرساله (من قائمة إعادة الاتصال مثلًا).
                    currentRoom.markActionProcessed(token, message.actionId)
                }
            }
            // حتى الفعل المكرر يرد بلقطة حديثة، فلا يبقى المرسل بلا أثر مرئي.
            broadcastSnapshots()
        } catch (error: Exception) {
            runCatching {
                conn.send(
                    LanServerMessage(
                        type = "error",
                        error = error.message ?: "رُفض هذا الفعل",
                    ),
                )
            }
            // لقطة تصحيحية حتى لا تبقى شاشة العميل على حالة قديمة.
            broadcastSnapshots()
        }
    }

    /** يرسل لكل متصل لقطته المخصصة، ويحدّث شاشة المضيف نفسه. */
    private fun broadcastSnapshots() = synchronized(broadcastLock) {
        val currentRoom: LanRoom
        val hostSnapshot: LanSnapshot
        val perClient: List<Pair<ClientConn, LanSnapshot>>
        synchronized(roomLock) {
            currentRoom = room ?: return
            hostSnapshot = currentRoom.snapshotFor(hostToken)
            perClient = clientConns.entries.mapNotNull { (token, conn) ->
                runCatching { conn to currentRoom.snapshotFor(token) }.getOrNull()
            }
        }
        _state.update { it.copy(snapshot = hostSnapshot, status = statusFor(hostSnapshot, it.status)) }
        perClient.forEach { (conn, snapshot) ->
            // فشل الإرسال يعني اتصالًا ميتًا؛ أغلقه ليعيد العميل الاتصال
            // ويستلم لقطة حديثة، بدل ابتلاع الفشل فلا يصله السؤال أبدًا.
            val sent = runCatching {
                conn.send(LanServerMessage(type = "snapshot", snapshot = snapshot))
            }.isSuccess
            if (!sent) runCatching { conn.socket.close() }
        }
    }

    private suspend fun hostPingLoop(token: String, conn: ClientConn) {
        while (scope.isActive && clientConns[token] === conn && !conn.socket.isClosed) {
            delay(PING_INTERVAL_MS)
            val sent = runCatching { conn.send(LanServerMessage(type = "ping")) }.isSuccess
            if (!sent) {
                runCatching { conn.socket.close() }
                break
            }
        }
    }

    private suspend fun beaconLoop(code: String, hostName: String) {
        val socket = try {
            DatagramSocket().apply { broadcast = true }
        } catch (error: Exception) {
            return // الاكتشاف اختياري؛ الإدخال اليدوي يبقى متاحًا
        }
        beaconSocket = socket
        val payload = LanPorts.beacon(code, hostName).toByteArray(Charsets.UTF_8)
        try {
            while (scope.isActive && _state.value.mode == LanMode.HOST) {
                val targets = broadcastAddresses()
                targets.forEach { address ->
                    runCatching {
                        socket.send(
                            DatagramPacket(payload, payload.size, address, LanPorts.UDP_DISCOVERY),
                        )
                    }
                }
                delay(1000)
            }
        } finally {
            runCatching { socket.close() }
            if (beaconSocket === socket) beaconSocket = null
        }
    }

    /** فعل من واجهة المضيف نفسه، يمر بالقواعد نفسها كأفعال العملاء. */
    fun hostAction(rawMessage: LanClientMessage) {
        if (_state.value.mode != LanMode.HOST) return
        noteOutgoingAction(rawMessage.type)
        // أفعال المضيف تكتب في مقابس العملاء؛ لا تنفذها على خيط الواجهة أبدًا.
        scope.launch { hostActionOnIo(rawMessage) }
    }

    private fun hostActionOnIo(rawMessage: LanClientMessage) {
        if (_state.value.mode != LanMode.HOST) return
        val message = if (rawMessage.actionId.isBlank()) {
            rawMessage.copy(actionId = java.util.UUID.randomUUID().toString())
        } else {
            rawMessage
        }
        try {
            synchronized(roomLock) {
                val currentRoom = room ?: return
                if (currentRoom.isActionProcessed(hostToken, message.actionId)) return
                when (message.type) {
                    "ready" -> currentRoom.setReady(hostToken, message.ready)
                    "start" -> currentRoom.start(hostToken)
                    "ask" -> currentRoom.ask(
                        hostToken,
                        message.targetId,
                        LanCodec.decodeQuestion(message.questionType, message.questionValue),
                    )
                    "answer" -> currentRoom.answer(
                        hostToken,
                        com.naoufel.guesstheplayer.engine.Answer.valueOf(message.answer),
                    )
                    "undo" -> currentRoom.undoAnswer(hostToken)
                    "guess" -> currentRoom.guess(hostToken, message.targetId, message.footballerId)
                    "end_turn" -> currentRoom.endTurn(hostToken)
                    "next_round" -> currentRoom.startNextRound(hostToken)
                    "kick" -> currentRoom.kickDisconnected(hostToken, message.targetId)
                    else -> throw IllegalArgumentException("فعل غير معروف: ${message.type}")
                }
                currentRoom.markActionProcessed(hostToken, message.actionId)
            }
            broadcastSnapshots()
        } catch (error: Exception) {
            showError(error.message ?: "رُفض هذا الفعل")
        }
    }

    /** يغلق المضيف الغرفة ويُعلم الجميع قبل قطع الاتصال. */
    fun closeRoom() {
        intentionalClose = true
        scope.launch {
            clientConns.values.forEach { conn ->
                runCatching {
                    conn.send(
                        LanServerMessage(
                            type = "room_closed",
                            error = "أغلق المضيف الغرفة، فانتهت الجلسة.",
                        ),
                    )
                }
            }
            delay(150)
            shutdownHost()
            resetToNone()
        }
    }

    private fun shutdownHost() {
        runCatching { serverSocket?.close() }
        runCatching { beaconSocket?.close() }
        clientConns.values.forEach { runCatching { it.socket.close() } }
        clientConns.clear()
        synchronized(roomLock) {
            room = null
            hostToken = ""
            serverSocket = null
        }
        releaseMulticastLock()
    }

    // ------------------------------------------------------------------
    // العميل
    // ------------------------------------------------------------------

    fun joinRoom(name: String, ip: String, port: Int, code: String) {
        if (_state.value.mode != LanMode.NONE) return
        val cleanName = name.trim()
        val cleanIp = ip.trim()
        val cleanCode = code.trim()
        when {
            cleanName.isEmpty() -> return showError("اكتب اسمك أولًا")
            cleanIp.isEmpty() -> return showError("أدخل عنوان IP الخاص بالمضيف أو اختر غرفة مكتشفة")
            cleanCode.length != 4 || !cleanCode.all { it.isDigit() } ->
                return showError("رمز الغرفة أربعة أرقام كما يظهر عند المضيف")
        }
        intentionalClose = false
        prefs?.edit()?.putString("last_name", cleanName)?.apply()
        myToken = ""
        lastHostIp = cleanIp
        lastHostPort = port
        lastRoomCode = cleanCode
        _state.update {
            it.copy(
                mode = LanMode.CLIENT,
                myName = cleanName,
                roomCode = cleanCode,
                connecting = true,
                error = null,
                closedMessage = null,
                status = "جارٍ الاتصال بالمضيف...",
            )
        }
        scope.launch { connectClient(isReconnect = false) }
    }

    private suspend fun connectClient(isReconnect: Boolean) {
        try {
            val socket = withContext(Dispatchers.IO) {
                Socket().apply {
                    tcpNoDelay = true
                    connect(java.net.InetSocketAddress(lastHostIp, lastHostPort), CONNECT_TIMEOUT_MS)
                    soTimeout = READ_TIMEOUT_MS
                }
            }
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            clientSocket = socket
            clientWriter = writer
            sendClientMessage(
                LanClientMessage(
                    type = "join",
                    name = _state.value.myName,
                    code = lastRoomCode,
                    token = myToken,
                ),
            )
            val firstLine = withContext(Dispatchers.IO) { reader.readLine() }
                ?: throw IllegalStateException("أغلق المضيف الاتصال قبل إتمام الانضمام")
            val welcome = LanCodec.decodeServer(firstLine)
            when (welcome.type) {
                "welcome" -> {
                    myToken = welcome.token
                    _state.update {
                        it.copy(
                            connecting = false,
                            reconnecting = false,
                            snapshot = welcome.snapshot,
                            roomCode = welcome.roomCode.ifBlank { it.roomCode },
                            status = if (isReconnect) {
                                "أُعيد الاتصال، وعدت إلى مقعدك"
                            } else {
                                "انضممت إلى الغرفة"
                            },
                            error = null,
                        )
                    }
                    flushPendingClientActions()
                    scope.launch { clientPingLoop(socket) }
                    clientReadLoop(socket, reader)
                }
                "error" -> throw IllegalStateException(welcome.error.ifBlank { "رُفض الانضمام" })
                else -> throw IllegalStateException("رد غير متوقع من المضيف")
            }
        } catch (error: Exception) {
            runCatching { clientSocket?.close() }
            clientSocket = null
            clientWriter = null
            if (intentionalClose) return
            if (myToken.isNotBlank()) {
                reconnectLoop()
            } else {
                showError(
                    (error.message ?: "تعذر الاتصال بالمضيف") +
                        "\nتأكد أن الهاتفين على شبكة Wi-Fi نفسها، أو أن أحدهما متصل " +
                        "بنقطة اتصال الآخر، وأن عنوان IP ورمز الغرفة صحيحان.",
                )
                resetToNone(keepError = true)
            }
        }
    }


    /** يعيد إرسال الأفعال المعلقة بعد نجاح الاتصال/إعادة الاتصال. */
    private fun flushPendingClientActions() {
        while (true) {
            val next = pendingClientActions.poll() ?: return
            val sent = runCatching { sendClientMessage(next) }.isSuccess
            if (!sent) {
                pendingClientActions.add(next)
                return
            }
        }
    }

    private suspend fun clientReadLoop(socket: Socket, reader: BufferedReader) {
        try {
            while (true) {
                val line = withContext(Dispatchers.IO) { reader.readLine() } ?: break
                if (line.isBlank()) continue
                val message = runCatching { LanCodec.decodeServer(line) }.getOrNull() ?: continue
                when (message.type) {
                    // لا نمسح الخطأ هنا: لقطة تصحيحية تلي رسالة خطأ مباشرة،
                    // ومسحه كان يجعل رفض السؤال صامتًا لا يراه المرسل.
                    "snapshot" -> _state.update {
                        val snapshot = message.snapshot ?: it.snapshot
                        it.copy(
                            snapshot = snapshot,
                            status = snapshot?.let { snap -> statusFor(snap, it.status) }
                                ?: it.status,
                        )
                    }
                    "ping" -> sendClientMessage(LanClientMessage(type = "pong"))
                    "pong" -> Unit
                    "error" -> showError(message.error.ifBlank { "رُفض هذا الفعل" })
                    "room_closed" -> {
                        intentionalClose = true
                        _state.update {
                            it.copy(
                                closedMessage = message.error.ifBlank {
                                    "أغلق المضيف الغرفة، فانتهت الجلسة."
                                },
                            )
                        }
                        break
                    }
                }
            }
        } catch (error: Exception) {
            // انقطاع أو مهلة قراءة: تُعالج في الأسفل كفقدان اتصال.
        }
        runCatching { socket.close() }
        if (clientSocket === socket) {
            clientSocket = null
            clientWriter = null
        }
        if (!intentionalClose && _state.value.mode == LanMode.CLIENT && myToken.isNotBlank()) {
            reconnectLoop()
        }
    }

    /** إعادة اتصال تلقائية بالرمز لمدة دقيقة، بمهلات متزايدة. */
    private suspend fun reconnectLoop() {
        if (intentionalClose) return
        _state.update {
            it.copy(
                reconnecting = true,
                status = "انقطع الاتصال بالمضيف؛ جارٍ إعادة الاتصال تلقائيًا...",
            )
        }
        val deadline = System.currentTimeMillis() + RECONNECT_WINDOW_MS
        var backoff = 1000L
        while (!intentionalClose && System.currentTimeMillis() < deadline) {
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(8000L)
            try {
                val socket = withContext(Dispatchers.IO) {
                    Socket().apply {
                        tcpNoDelay = true
                        connect(
                            java.net.InetSocketAddress(lastHostIp, lastHostPort),
                            CONNECT_TIMEOUT_MS,
                        )
                        soTimeout = READ_TIMEOUT_MS
                    }
                }
                val writer = BufferedWriter(
                    OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8),
                )
                val reader = BufferedReader(
                    InputStreamReader(socket.getInputStream(), Charsets.UTF_8),
                )
                clientSocket = socket
                clientWriter = writer
                sendClientMessage(
                    LanClientMessage(
                        type = "join",
                        name = _state.value.myName,
                        code = lastRoomCode,
                        token = myToken,
                    ),
                )
                val firstLine = withContext(Dispatchers.IO) { reader.readLine() }
                val welcome = firstLine?.let { LanCodec.decodeServer(it) }
                if (welcome?.type == "welcome") {
                    _state.update {
                        it.copy(
                            reconnecting = false,
                            snapshot = welcome.snapshot,
                            status = "أُعيد الاتصال، وعدت إلى مقعدك وبطاقتك",
                            error = null,
                        )
                    }
                    flushPendingClientActions()
                    scope.launch { clientPingLoop(socket) }
                    clientReadLoop(socket, reader)
                    return
                }
                runCatching { socket.close() }
                if (welcome?.type == "error") {
                    // الغرفة لم تعد تعرف جلستنا؛ لا فائدة من المحاولة مجددًا.
                    intentionalClose = true
                    _state.update {
                        it.copy(
                            reconnecting = false,
                            closedMessage = welcome.error.ifBlank {
                                "انتهت جلستك في الغرفة؛ انضم من جديد برمز الغرفة."
                            },
                        )
                    }
                    return
                }
            } catch (error: Exception) {
                runCatching { clientSocket?.close() }
                clientSocket = null
                clientWriter = null
            }
        }
        if (!intentionalClose) {
            _state.update {
                it.copy(
                    reconnecting = false,
                    closedMessage = "تعذرت إعادة الاتصال بالمضيف خلال دقيقة. " +
                        "تأكد أن الهاتفين ما زالا على الشبكة نفسها، ثم انضم من جديد.",
                )
            }
        }
    }

    private suspend fun clientPingLoop(socket: Socket) {
        while (scope.isActive && clientSocket === socket && !socket.isClosed) {
            delay(PING_INTERVAL_MS)
            val sent = runCatching {
                sendClientMessage(LanClientMessage(type = "ping"))
            }.isSuccess
            if (!sent) {
                runCatching { socket.close() }
                break
            }
        }
    }

    /** فعل من واجهة العميل إلى المضيف، مختوم بمعرّف فريد لمنع التكرار. */
    fun clientAction(message: LanClientMessage) {
        if (_state.value.mode != LanMode.CLIENT) return
        noteOutgoingAction(message.type)
        val stamped = if (message.actionId.isBlank()) {
            message.copy(actionId = java.util.UUID.randomUUID().toString())
        } else {
            message
        }
        scope.launch {
            val sent = runCatching { sendClientMessage(stamped) }.isSuccess
            if (!sent && !intentionalClose) {
                // لا يضيع الفعل (سؤالًا كان أو غيره): يُحفظ ويُعاد إرساله
                // تلقائيًا بعد إعادة الاتصال.
                pendingClientActions.add(stamped)
                showError("انقطع الاتصال لحظة؛ سيُرسل فعلك تلقائيًا عند عودته")
                runCatching { clientSocket?.close() }
            }
        }
    }

    private fun sendClientMessage(message: LanClientMessage) {
        val writer = clientWriter ?: throw IllegalStateException("لا اتصال بالمضيف")
        synchronized(clientWriteLock) {
            writer.write(LanCodec.encodeClient(message))
            writer.newLine()
            writer.flush()
        }
    }

    /** مغادرة العميل للغرفة مقصودًا. */
    fun leaveRoom() {
        intentionalClose = true
        scope.launch {
            runCatching { sendClientMessage(LanClientMessage(type = "leave")) }
            delay(100)
            runCatching { clientSocket?.close() }
            clientSocket = null
            clientWriter = null
            myToken = ""
            resetToNone()
        }
    }

    // ------------------------------------------------------------------
    // الاكتشاف
    // ------------------------------------------------------------------

    fun startDiscovery() {
        if (discoveryJob?.isActive == true) return
        acquireMulticastLock()
        _state.update { it.copy(discovering = true, localIps = localIpv4Addresses()) }
        discoveryJob = scope.launch {
            val socket = try {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(java.net.InetSocketAddress(LanPorts.UDP_DISCOVERY))
                    soTimeout = 1000
                }
            } catch (error: Exception) {
                _state.update { it.copy(discovering = false) }
                return@launch
            }
            discoverySocket = socket
            val buffer = ByteArray(512)
            try {
                while (isActive) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        withContext(Dispatchers.IO) { socket.receive(packet) }
                        val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val room = LanPorts.parseBeacon(text, packet.address.hostAddress ?: "")
                        if (room != null && room.ip.isNotBlank()) {
                            _state.update { state ->
                                val others = state.discovered.filterNot {
                                    it.ip == room.ip && it.code == room.code
                                }
                                state.copy(discovered = (others + room).sortedBy { it.hostName })
                            }
                        }
                    } catch (timeout: SocketTimeoutException) {
                        val cutoff = System.currentTimeMillis() - 4000
                        _state.update { state ->
                            state.copy(
                                discovered = state.discovered.filter {
                                    it.lastSeenMillis >= cutoff
                                },
                            )
                        }
                    } catch (error: Exception) {
                        break
                    }
                }
            } finally {
                runCatching { socket.close() }
                if (discoverySocket === socket) discoverySocket = null
                _state.update { it.copy(discovering = false) }
            }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        runCatching { discoverySocket?.close() }
        discoverySocket = null
        _state.update { it.copy(discovering = false) }
        if (_state.value.mode == LanMode.NONE) releaseMulticastLock()
    }

    // ------------------------------------------------------------------
    // مساعدات
    // ------------------------------------------------------------------

    /** يعرض خطأ للمستخدم بدل ابتلاعه (مثل فعل بلا جلسة شبكة). */
    fun surfaceError(message: String) = showError(message)

    /** عند بدء فعل جديد: نمسح خطأ قديمًا ونظهر أن السؤال في طريقه. */
    private fun noteOutgoingAction(type: String) {
        _state.update {
            it.copy(
                error = null,
                status = if (type == "ask") "جارٍ إرسال سؤالك..." else it.status,
            )
        }
    }

    /** حالة مرئية تؤكد وصول السؤال: معلق باسمي يعني أنه وصل فعلًا. */
    private fun statusFor(snapshot: LanSnapshot, previous: String?): String? {
        val pending = snapshot.pendingQuestion ?: return previous
        return when {
            pending.askerId == snapshot.yourId -> "✅ وصل سؤالك؛ بانتظار الإجابة"
            pending.targetId == snapshot.yourId -> "❓ وصلك سؤال؛ أجب عنه"
            else -> previous
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clearClosedMessage() {
        _state.update { it.copy(closedMessage = null) }
        if (_state.value.mode == LanMode.CLIENT) {
            intentionalClose = true
            runCatching { clientSocket?.close() }
            clientSocket = null
            clientWriter = null
            myToken = ""
            resetToNone()
        }
    }

    fun dispose() {
        intentionalClose = true
        stopDiscovery()
        shutdownHost()
        runCatching { clientSocket?.close() }
    }

    private fun resetToNone(keepError: Boolean = false) {
        _state.update { state ->
            LanUiState(
                discovered = state.discovered,
                discovering = state.discovering,
                localIps = localIpv4Addresses(),
                error = if (keepError) state.error else null,
            )
        }
    }

    private fun showError(message: String) {
        _state.update { it.copy(error = message, connecting = false) }
    }

    private fun acquireMulticastLock() {
        if (multicastLock?.isHeld == true) return
        val context = appContext ?: return
        runCatching {
            val wifi = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("guess-the-player-lan").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 5000
        private const val READ_TIMEOUT_MS = 15000
        private const val PING_INTERVAL_MS = 5000L
        private const val RECONNECT_WINDOW_MS = 60000L

        /**
         * عناوين IPv4 لهذا الهاتف على واجهاته النشطة (Wi-Fi أو نقطة اتصال)،
         * ليعرضها المضيف على أصدقائه للإدخال اليدوي عند الحاجة.
         */
        fun localIpv4Addresses(): List<String> {
            val addresses = mutableListOf<String>()
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val networkInterface = interfaces.nextElement()
                    if (!networkInterface.isUp || networkInterface.isLoopback) continue
                    val inetAddresses = networkInterface.inetAddresses
                    while (inetAddresses.hasMoreElements()) {
                        val address = inetAddresses.nextElement()
                        if (address is Inet4Address && !address.isLoopbackAddress) {
                            addresses += "${address.hostAddress} (${networkInterface.name})"
                        }
                    }
                }
            }
            return addresses.distinct()
        }

        /** عناوين البث: العام وبث كل شبكة فرعية محلية (يفيد مع نقطة الاتصال). */
        private fun broadcastAddresses(): List<InetAddress> {
            val targets = mutableListOf<InetAddress>()
            runCatching { targets += InetAddress.getByName("255.255.255.255") }
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val networkInterface = interfaces.nextElement()
                    if (!networkInterface.isUp || networkInterface.isLoopback) continue
                    networkInterface.interfaceAddresses.forEach { interfaceAddress ->
                        interfaceAddress.broadcast?.let { targets += it }
                    }
                }
            }
            return targets.distinct()
        }
    }
}
