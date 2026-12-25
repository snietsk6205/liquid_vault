package dev.liquid.vault.files

import android.app.Activity
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Binder
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import dev.liquid.vault.Env
import dev.liquid.vault.bridge.AccessLog
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.core.common.AccessEntry
import dev.liquid.vault.core.common.FileItem
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.ShareEntry
import dev.liquid.vault.core.common.VaultJson
import dev.liquid.vault.diag.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.FileNotFoundException
import java.security.SecureRandom

/**
 * Open with and Share from the file manager (Phase 3, D70): each file gets a one-time link to Liquid Vault's own share
 * provider, given only to the app you pick (Android's grant on the intent). The access rules do not apply: you chose
 * the app. Every read is still in the access log ("you opened it"). Links last a day.
 */
object Shares {
    private const val DAY = 24 * 3600_000L
    private const val PREFIX = "share:"
    private val random = SecureRandom()

    fun authority(context: Context) = "${context.packageName}.share"

    fun offer(context: Context, side: FileSide, item: FileItem): Uri {
        val token = ByteArray(18).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val entry = ShareEntry(side, item.path, item.name, item.mime, item.size, System.currentTimeMillis() + DAY)
        val prefs = Prefs.of(context)
        val edit = prefs.edit().putString(PREFIX + token, VaultJson.encodeToString(ShareEntry.serializer(), entry))
        // Old links go.
        prefs.all.keys.filter { it.startsWith(PREFIX) }.forEach { key ->
            val e = runCatching { VaultJson.decodeFromString(ShareEntry.serializer(), prefs.getString(key, "") ?: "") }.getOrNull()
            if (e == null || e.until < System.currentTimeMillis()) edit.remove(key)
        }
        edit.apply()
        return Uri.Builder().scheme("content").authority(authority(context)).appendPath(token).appendPath(item.name).build()
    }

    fun lookup(context: Context, uri: Uri): ShareEntry? {
        val token = uri.pathSegments.firstOrNull() ?: return null
        val json = Prefs.of(context).getString(PREFIX + token, null) ?: return null
        return runCatching { VaultJson.decodeFromString(ShareEntry.serializer(), json) }.getOrNull()?.takeIf { it.until >= System.currentTimeMillis() }
    }

    /**
     * A tap on a file (0.6.0, D85; Med: tap opens it): Android's own app for its kind opens it, or Android asks once which
     * app when there is no default. The link goes only to that app.
     */
    fun open(activity: Activity, side: FileSide, item: FileItem): Outcome = runCatching {
        val uri = offer(activity, side, item)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, item.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activity.startActivity(view)
        Outcome(true, "")
    }.getOrElse {
        if (it is android.content.ActivityNotFoundException) Outcome(false, "no app opens ${item.name}: hold it, then Open with…")
        else Outcome(false, "could not open ${item.name}: ${it.message ?: it.javaClass.simpleName}")
    }

    /** "Open with…": Android's chooser of apps that open this kind of file, with the link given to the one you pick. */
    fun openWith(activity: Activity, side: FileSide, item: FileItem): Outcome = runCatching {
        val uri = offer(activity, side, item)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, item.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activity.startActivity(Intent.createChooser(view, "Open ${item.name} with"))
        Outcome(true, "")
    }.getOrElse { Outcome(false, "no app can open ${item.name}") }

    /** "Share": Android's share sheet with the files, each link given to the app you pick. */
    fun share(activity: Activity, side: FileSide, items: List<FileItem>): Outcome = runCatching {
        val uris = items.filter { !it.isDir }.map { offer(activity, side, it) }
        require(uris.isNotEmpty()) { "folders cannot be shared: choose files" }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]).setType(items.first { !it.isDir }.mime)
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)).setType("*/*")
        }
        send.clipData = ClipData.newRawUri("files", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Not to Liquid Vault itself: Copy to… is for that.
        activity.startActivity(Intent.createChooser(send, "Share").putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(dev.liquid.vault.SideComponents.send(activity))))
        Outcome(true, "")
    }.getOrElse { Outcome(false, it.message ?: "could not share") }
}

/** Serves the links of [Shares]: read-only, only to an app that was given the link. */
class ShareProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        context?.let { Env.init(it) }
        return true
    }

    private fun entry(uri: Uri): ShareEntry = Shares.lookup(context ?: throw FileNotFoundException("no context"), uri) ?: throw FileNotFoundException("this link has expired")

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val e = entry(uri)
        val cols = projection?.filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }?.toTypedArray()?.takeIf { it.isNotEmpty() }
            ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols).apply { addRow(cols.map { if (it == OpenableColumns.DISPLAY_NAME) e.name else e.size }) }
    }

    override fun getType(uri: Uri): String? = runCatching { entry(uri).mime }.getOrNull()

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Liquid Vault's shared files are read-only")
        val e = entry(uri)
        AccessLog.add(AccessEntry(System.currentTimeMillis(), "S", callingPackage, Binder.getCallingUid() / 100_000, "read", "${e.side.label}: ${e.path}", true, "you opened or shared it from Liquid Vault's files"))
        return FileSources.of(e.side).readDescriptor(e.path)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/**
 * The Locked folder's lock (D65, Med's choice): Android's own check, fingerprint, face or the phone's PIN, each time
 * it is opened; it locks again when Liquid Vault leaves the screen.
 */
object LockedGate {
    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun lock() {
        _open.value = false
    }

    @Volatile private var leftAt = 0L

    /** You left Liquid Vault: the folder locks now, or [after] a while (Settings › Files › The Locked folder locks). */
    fun left(after: String) {
        if (after == "leave") lock() else leftAt = android.os.SystemClock.elapsedRealtime()
    }

    /** You came back: it locks if you were away longer than [after] allows. */
    fun back(after: String) {
        val window = when (after) {
            "1m" -> 60_000L
            "5m" -> 300_000L
            else -> 0L
        }
        if (leftAt > 0 && android.os.SystemClock.elapsedRealtime() - leftAt >= window) lock()
        leftAt = 0
    }

    /** Why the phone cannot check you, or null when it can. */
    fun cannotCheck(context: Context): String? = when (context.getSystemService(BiometricManager::class.java).canAuthenticate(AUTH)) {
        BiometricManager.BIOMETRIC_SUCCESS -> null
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "set a screen lock (PIN, pattern or password) in Android's settings first"
        else -> "this phone cannot check you right now"
    }

    fun unlock(activity: Activity, onResult: (Outcome) -> Unit) {
        cannotCheck(activity)?.let { return onResult(Outcome(false, it)) }
        val prompt = BiometricPrompt.Builder(activity)
            .setTitle("Open the Locked folder")
            .setSubtitle("Liquid Vault")
            .setAllowedAuthenticators(AUTH)
            .build()
        prompt.authenticate(
            CancellationSignal(),
            activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    _open.value = true
                    onResult(Outcome(true, ""))
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(Outcome(false, errString.toString()))
                }
            },
        )
    }
}
