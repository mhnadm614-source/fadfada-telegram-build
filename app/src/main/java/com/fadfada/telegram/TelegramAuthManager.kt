package com.fadfada.telegram

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale

/**
 * Owns the single TDLib client for this app process and exposes only the
 * authentication steps needed by the sign-in screen.
 */
internal object TelegramAuthManager {
    data class UiState(
        val stage: Stage = Stage.IDLE,
        val message: String = "لم يبدأ الاتصال بعد"
    )

    enum class Stage {
        IDLE, INITIALIZING, WAIT_PHONE, WAIT_CODE, WAIT_PASSWORD, READY, ERROR
    }

    fun interface StateListener {
        fun onState(state: UiState)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var client: Client? = null
    @Volatile private var listener: StateListener? = null
    @Volatile private var currentState = UiState()
    @Volatile private var inputStage = Stage.WAIT_PHONE

    fun currentState(): UiState = currentState

    private fun publish(stage: Stage, message: String) {
        val next = UiState(stage, message)
        currentState = next
        mainHandler.post { listener?.onState(next) }
    }

    fun start(context: Context, stateListener: StateListener) {
        listener = stateListener
        mainHandler.post { stateListener.onState(currentState) }
        val existingClient = client
        if (existingClient != null) {
            if (currentState.stage != Stage.ERROR) return
            publish(Stage.INITIALIZING, "جارٍ إعادة تهيئة اتصال Telegram…")
            existingClient.send(TdApi.Close()) { result ->
                if (result is TdApi.Error) {
                    publish(Stage.ERROR, "تعذرت إعادة تهيئة اتصال Telegram: ${result.message}")
                } else {
                    if (client === existingClient) client = null
                    TelegramChatStore.attach(null)
                    start(context.applicationContext, stateListener)
                }
            }
            return
        }

        val apiId = TelegramCredentialsStore.readApiId(context).toIntOrNull()
        val apiHash = try {
            TelegramCredentialsStore.readApiHash(context)
        } catch (error: Exception) {
            publish(Stage.ERROR, "تعذرت قراءة بيانات Telegram المحفوظة. أعد حفظها من الإعدادات.")
            null
        }

        if (apiId == null || apiHash.isNullOrBlank()) {
            publish(Stage.ERROR, "احفظ API ID وAPI HASH أولاً من إعدادات ربط الحساب.")
            return
        }

        publish(Stage.INITIALIZING, "جارٍ تهيئة اتصال Telegram…")
        try {
            val appContext = context.applicationContext
            val databaseDir = File(appContext.filesDir, "tdlib/database").apply { mkdirs() }
            val filesDir = File(appContext.filesDir, "tdlib/files").apply { mkdirs() }

            client = Client.create(
                { update ->
                    if (update is TdApi.UpdateAuthorizationState) {
                        handleAuthorizationState(update.authorizationState, apiId, apiHash, databaseDir, filesDir)
                    } else if (update is TdApi.Update) {
                        TelegramChatStore.handleUpdate(update)
                    }
                },
                { error -> publish(Stage.ERROR, "خطأ داخلي في TDLib: ${error.message ?: "غير معروف"}") },
                { error -> publish(Stage.ERROR, "خطأ داخلي في TDLib: ${error.message ?: "غير معروف"}") }
            )
        } catch (error: Throwable) {
            client = null
            publish(Stage.ERROR, "تعذر تشغيل مكتبة Telegram على هذا الجهاز: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun handleAuthorizationState(
        state: TdApi.AuthorizationState,
        apiId: Int,
        apiHash: String,
        databaseDir: File,
        filesDir: File
    ) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                val params = TdApi.SetTdlibParameters(
                    false,
                    databaseDir.absolutePath,
                    filesDir.absolutePath,
                    byteArrayOf(),
                    true,
                    true,
                    true,
                    false,
                    apiId,
                    apiHash,
                    Locale.getDefault().toLanguageTag().ifBlank { "en" },
                    Build.MODEL ?: "Android",
                    Build.VERSION.RELEASE ?: "",
                    "0.4"
                )
                client?.send(params) { result ->
                    if (result is TdApi.Error) publish(Stage.ERROR, "رفض Telegram إعداد الاتصال: ${result.message}")
                }
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                inputStage = Stage.WAIT_PHONE
                publish(Stage.WAIT_PHONE, "أدخل رقم هاتفك بصيغة دولية، مثل +49…")
            }
            is TdApi.AuthorizationStateWaitCode -> {
                inputStage = Stage.WAIT_CODE
                publish(Stage.WAIT_CODE, "أدخل رمز تسجيل الدخول الذي أرسله Telegram.")
            }
            is TdApi.AuthorizationStateWaitPassword -> {
                inputStage = Stage.WAIT_PASSWORD
                publish(Stage.WAIT_PASSWORD, "أدخل كلمة مرور التحقق بخطوتين.")
            }
            is TdApi.AuthorizationStateReady -> {
                publish(Stage.READY, "تم تسجيل الدخول إلى Telegram بنجاح.")
                TelegramChatStore.attach(client)
            }
            is TdApi.AuthorizationStateClosed -> {
                client = null
                TelegramChatStore.attach(null)
                publish(Stage.IDLE, "تم إغلاق اتصال Telegram.")
            }
            else -> publish(Stage.INITIALIZING, "Telegram يجهّز جلسة الاتصال…")
        }
    }

    fun submitPhone(phone: String) {
        val normalized = phone.trim().replace(" ", "").replace("-", "")
        if (!normalized.startsWith("+") || normalized.length !in 8..16) {
            publish(Stage.WAIT_PHONE, "أدخل رقم الهاتف مع رمز الدولة، وابدأ بعلامة +.")
            return
        }
        send(TdApi.SetAuthenticationPhoneNumber(normalized, null))
    }

    fun submitCode(code: String) {
        val normalized = code.trim().replace(" ", "").replace("-", "")
        if (normalized.isBlank()) {
            publish(Stage.WAIT_CODE, "أدخل رمز Telegram.")
            return
        }
        send(TdApi.CheckAuthenticationCode(normalized))
    }

    fun submitPassword(password: String) {
        if (password.isBlank()) {
            publish(Stage.WAIT_PASSWORD, "أدخل كلمة مرور التحقق بخطوتين.")
            return
        }
        send(TdApi.CheckAuthenticationPassword(password))
    }

    private fun send(function: TdApi.Function<*>) {
        val activeClient = client
        if (activeClient == null) {
            publish(Stage.ERROR, "اتصال Telegram غير مهيأ. أعد بدء الربط.")
            return
        }
        activeClient.send(function) { result ->
            if (result is TdApi.Error) {
                publish(inputStage, "Telegram: ${result.message} (رمز ${result.code})")
            }
        }
    }
}
