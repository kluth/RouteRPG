package app.kiloquest

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

/** Export to a chosen mail app only. Does not send or contact a service. */
internal object DiagnosticMail {
    private const val MAX_REPORT_BYTES = 5 * 1024 * 1024
    private val address = Regex("^[A-Za-z0-9._+%'-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}$")
    fun validRecipient(value: String) = value.trim().length <= 254 && address.matches(value.trim())
    private fun directory(context: Context) = File(context.cacheDir, "shared/diagnostics")
    private fun authority(context: Context) = context.packageName + ".diagnosticfile"
    private fun uri(context: Context, f: File) = FileProvider.getUriForFile(context, authority(context), f)

    internal fun emailIntent(recipient: String, subject: String, text: String, uri: Uri, pkg: String): Intent {
        require(validRecipient(recipient) && pkg.isNotBlank())
        return Intent(Intent.ACTION_SEND).setPackage(pkg).setType("application/json")
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient.trim()))
            .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri("Kilo Quest diagnostics", uri) }
    }
    fun open(context: Context, recipient: String, report: String, expiresAt: Long): Boolean {
        val app = context.applicationContext as? KiloQuestApp ?: return false
        if (!app.canRecordDiagnostics() || !validRecipient(recipient)) return false
        val bytes = report.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_REPORT_BYTES || expiresAt <= System.currentTimeMillis()) return false
        val mailAsk = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        @Suppress("DEPRECATION")
        val packages = context.packageManager.queryIntentActivities(mailAsk, 0)
            .map { it.activityInfo.packageName }.distinct()
        if (packages.isEmpty()) return false
        purgeExpired(context)
        val f = File(directory(context), "${expiresAt}_${UUID.randomUUID()}.json")
        return runCatching {
            f.parentFile?.mkdirs()
            f.writeBytes(bytes)
            val attachment = uri(context, f)
            val candidates = packages.mapNotNull { pkg ->
                val send = emailIntent(recipient, context.getString(R.string.diag_mail_subject),
                    context.getString(R.string.diag_mail_text), attachment, pkg)
                @Suppress("DEPRECATION")
                send.takeIf { context.packageManager.resolveActivity(it, 0) != null }
            }
            if (candidates.isEmpty()) { f.delete(); return false }
            val chooser = Intent.createChooser(candidates.first(), context.getString(R.string.diag_send_draft))
            if (candidates.size > 1)
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, candidates.drop(1).toTypedArray())
            context.startActivity(chooser)
            true
        }.getOrElse { f.delete(); false }
    }
    private fun remove(context: Context, f: File) {
        runCatching { context.revokeUriPermission(uri(context, f), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        f.delete()
    }
    fun clearAttachments(context: Context) {
        directory(context).listFiles()?.filter { it.isFile }?.forEach { remove(context,it) }
    }
    fun purgeExpired(context: Context) {
        val now = System.currentTimeMillis()
        directory(context).listFiles()?.filter { it.isFile && !validFileName(it.name,now) }?.forEach { remove(context,it) }
    }
    internal fun validFileName(name: String, now: Long): Boolean {
        val until = name.substringBefore('_').toLongOrNull() ?: return false
        return name.endsWith(".json") && until > now && until-now <= DIAGNOSTIC_TTL_MS
    }
}

/** URI grants only the exported copy, and cannot open new descriptors after expiry or role change. */
class DiagnosticAttachmentProvider : FileProvider() {
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val a = context?.applicationContext as? KiloQuestApp
        if (mode != "r" || a?.canRecordDiagnostics() != true ||
            !DiagnosticMail.validFileName(uri.lastPathSegment.orEmpty(), System.currentTimeMillis()))
            throw FileNotFoundException()
        return super.openFile(uri,mode) ?: throw FileNotFoundException()
    }
}

