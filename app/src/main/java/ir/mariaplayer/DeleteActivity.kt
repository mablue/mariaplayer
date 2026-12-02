package ir.mariaplayer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import ir.mariaplayer.playback.ACTION_TRACK_DELETED
import ir.mariaplayer.playback.EXTRA_DELETED_TRACK_ID
import ir.mariaplayer.playback.EXTRA_DELETED_TRACK_IDS
import ir.mariaplayer.playback.EXTRA_DELETED_URI
import ir.mariaplayer.playback.EXTRA_DELETED_URIS

class DeleteActivity : ComponentActivity() {

    private data class DeleteTarget(val uri: Uri, val trackId: Long)

    private var pendingTargets: List<DeleteTarget> = emptyList()
    private var alreadyGoneTargets: List<DeleteTarget> = emptyList()
    private var singleTitle: String = ""
    private var batchDoneMessage: String? = null
    private var batchMode: Boolean = false

    // Queue for pre-R (< Android 11) sequential direct/recoverable deletion
    private val directQueue = ArrayDeque<DeleteTarget>()
    private val directDeleted = mutableListOf<DeleteTarget>()
    private var activeRecoverableTarget: DeleteTarget? = null

    private val deleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (result.resultCode == Activity.RESULT_OK) {
                val allDeleted = pendingTargets + alreadyGoneTargets
                if (allDeleted.isNotEmpty()) {
                    showSuccessToast(allDeleted.size)
                    notifyDeleted(allDeleted)
                }
            }
            finish()
        } else {
            val active = activeRecoverableTarget
            activeRecoverableTarget = null
            if (result.resultCode == Activity.RESULT_OK && active != null) {
                directDeleted += active
            }
            processDirectQueue()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val uriStrList = intent.getStringArrayListExtra(EXTRA_URIS)
        val idArray = intent.getLongArrayExtra(EXTRA_TRACK_IDS)
        batchDoneMessage = intent.getStringExtra(EXTRA_BATCH_DONE_MSG)

        val targets: List<DeleteTarget> = if (!uriStrList.isNullOrEmpty()) {
            batchMode = true
            uriStrList.mapIndexed { idx, s ->
                val tid = if (idArray != null && idx < idArray.size) idArray[idx] else -1L
                DeleteTarget(Uri.parse(s), tid)
            }
        } else {
            batchMode = false
            val uriStr = intent.getStringExtra(EXTRA_URI)
            singleTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
            val tid = intent.getLongExtra(EXTRA_DELETED_TRACK_ID, -1L)
            if (uriStr == null) { finish(); return }
            listOf(DeleteTarget(Uri.parse(uriStr), tid))
        }

        if (targets.isEmpty()) { finish(); return }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val existing = mutableListOf<DeleteTarget>()
            val gone = mutableListOf<DeleteTarget>()
            for (t in targets) {
                if (uriExistsInMediaStore(t.uri)) existing += t else gone += t
            }
            if (existing.isEmpty()) {
                if (gone.isNotEmpty()) {
                    showSuccessToast(gone.size)
                    notifyDeleted(gone)
                }
                finish()
                return
            }
            pendingTargets = existing
            alreadyGoneTargets = gone
            try {
                val pi = MediaStore.createDeleteRequest(
                    contentResolver,
                    existing.map { it.uri },
                )
                deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            } catch (_: Exception) {
                startDirectQueue(existing, gone)
            }
        } else {
            startDirectQueue(targets, emptyList())
        }
    }

    private fun uriExistsInMediaStore(uri: Uri): Boolean = try {
        contentResolver.query(
            uri,
            arrayOf(MediaStore.Audio.Media._ID),
            null,
            null,
            null,
        )?.use { it.moveToFirst() } ?: false
    } catch (_: Exception) {
        false
    }

    private fun startDirectQueue(
        targets: List<DeleteTarget>,
        alreadyGone: List<DeleteTarget>,
    ) {
        directQueue.clear()
        directQueue.addAll(targets)
        directDeleted.clear()
        directDeleted.addAll(alreadyGone)
        processDirectQueue()
    }

    private fun processDirectQueue() {
        while (directQueue.isNotEmpty()) {
            val target = directQueue.removeFirst()
            try {
                val rows = contentResolver.delete(target.uri, null, null)
                if (rows > 0 || !uriExistsInMediaStore(target.uri)) {
                    directDeleted += target
                }
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    handleRecoverableDelete(e, target)
                ) {
                    return
                }
                android.util.Log.w("DeleteActivity", "direct delete failed for ${target.uri}", e)
                if (!batchMode) {
                    Toast.makeText(this, "Delete failed: " + e.message, Toast.LENGTH_LONG).show()
                }
            }
        }
        if (directDeleted.isNotEmpty()) {
            showSuccessToast(directDeleted.size)
            notifyDeleted(directDeleted)
        } else if (!batchMode) {
            Toast.makeText(this, "Delete failed - no rows", Toast.LENGTH_LONG).show()
        }
        finish()
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun handleRecoverableDelete(e: Exception, target: DeleteTarget): Boolean {
        if (e !is android.app.RecoverableSecurityException) return false
        return try {
            activeRecoverableTarget = target
            deleteLauncher.launch(
                IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build()
            )
            true
        } catch (_: Exception) {
            activeRecoverableTarget = null
            false
        }
    }

    private fun showSuccessToast(count: Int) {
        val msg = if (batchMode) {
            batchDoneMessage ?: "Deleted $count files"
        } else {
            "Deleted: $singleTitle"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun notifyDeleted(targets: List<DeleteTarget>) {
        val uris = ArrayList<String>(targets.size)
        val ids = targets.mapNotNull { t ->
            uris.add(t.uri.toString())
            if (t.trackId > 0L) t.trackId else null
        }.toLongArray()
        val intent = Intent(ACTION_TRACK_DELETED)
            .setPackage(packageName)
            .putStringArrayListExtra(EXTRA_DELETED_URIS, uris)
            .putExtra(EXTRA_DELETED_TRACK_IDS, ids)
        if (targets.size == 1) {
            intent.putExtra(EXTRA_DELETED_URI, targets[0].uri.toString())
            if (targets[0].trackId > 0L) {
                intent.putExtra(EXTRA_DELETED_TRACK_ID, targets[0].trackId)
            }
        }
        sendBroadcast(intent)
    }

    companion object {
        const val EXTRA_URI = "delete_uri"
        const val EXTRA_TITLE = "delete_title"
        const val EXTRA_URIS = "delete_uris"
        const val EXTRA_TRACK_IDS = "delete_track_ids"
        const val EXTRA_BATCH_DONE_MSG = "delete_batch_done_msg"
    }
}
