package com.example.data

import android.content.Context
import com.example.R
import com.example.model.ActivityLog
import com.example.model.ActivityMode
import com.example.model.NetworkQuality
import com.example.model.NetworkSource
import com.example.model.SenderNode
import com.example.model.SenderStatus
import com.example.model.SessionStatus
import com.example.model.SharingSession
import com.example.model.UserProfile
import com.example.util.CryptoUtils
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FreenetRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private val failedPasswordAttempts = ConcurrentHashMap<String, Pair<Int, Long>>()

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

  fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user profile listen" }
    val path = "users/$uid"
    emitAll(
      db.collection("users").document(uid)
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          } else {
            null
          }
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.GET, path)
          }
          throw error
        }
    )
  }

  fun observeGlobalSenders(): Flow<List<SenderNode>> = flow {
    val uid = requireUserId()
    val path = "senders"
    emitAll(
      db.collection(path)
        .whereEqualTo("visibility", "GLOBAL")
        .snapshots()
        .map { snapshot ->
          val nowSec = Timestamp.now().seconds
          snapshot
            .toObjects(SenderNode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .filter { node ->
              val hbSec = node.lastHeartbeatAt?.seconds ?: nowSec
              val heartbeatFresh = (nowSec - hbSec) <= HEARTBEAT_EXPIRY_SECONDS
              node.parsedStatus != SenderStatus.OFFLINE && heartbeatFresh
            }
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeMySessions(userId: String): Flow<List<SharingSession>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user session listen" }
    val path = "sessions"
    emitAll(
      db.collection(path)
        .whereArrayContains("memberUids", uid)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            SharingSession::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeActivityLogs(userId: String): Flow<List<ActivityLog>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user log listen" }
    val path = "users/$uid/activity_logs"
    emitAll(
      db.collection("users").document(uid).collection("activity_logs")
        .orderBy("createdAt", Query.Direction.DESCENDING)
        .limit(50)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(ActivityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  suspend fun ensureUserProfile(defaultDisplayName: String, darkMode: Boolean): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
    return try {
      val uid = requireUserId()
      val ref = db.collection("users").document(uid)
      docPath = ref.path
      val snap = ref.get().await()
      if (!snap.exists()) {
        val safeName = defaultDisplayName.trim().ifBlank { "AM User" }.take(40).padEnd(2, ' ')
        val payload =
          mapOf(
            "userId" to uid,
            "displayName" to safeName,
            "darkMode" to darkMode,
            "totalBytesShared" to 0L,
            "totalBytesReceived" to 0L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ref.set(payload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateProfilePreferences(displayName: String, darkMode: Boolean): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
    return try {
      val uid = requireUserId()
      val safeName = displayName.trim().take(40)
      require(safeName.length >= 2) { "Display name must be at least 2 characters." }
      val ref = db.collection("users").document(uid)
      docPath = ref.path
      ref.update(
        mapOf(
          "displayName" to safeName,
          "darkMode" to darkMode,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun publishSenderNode(
    displayName: String,
    source: NetworkSource,
    region: String,
    quotaBytes: Long,
    maxReceivers: Int,
    password: String?,
    relayEndpoint: String,
    uploadSpeedMbps: Double,
    downloadSpeedMbps: Double,
    pingMs: Long,
    quality: NetworkQuality,
  ): Result<Unit> {
    var docPath = "senders/${auth.currentUser?.uid ?: "unauthenticated"}"
    return try {
      val uid = requireUserId()
      val safeName = displayName.trim().take(40)
      require(safeName.length >= 2) { "Sender display name must be at least 2 characters." }
      val safeRegion = region.trim().ifBlank { "Global" }.take(60)
      val boundedQuota = quotaBytes.coerceIn(1_048_576L, 107_374_182_400L)
      val boundedMaxReceivers = maxReceivers.coerceIn(1, 50)
      val hasPassword = !password.isNullOrBlank()
      val salt = if (hasPassword) CryptoUtils.generateSaltHex() else null
      val hash = if (!password.isNullOrBlank() && salt != null) CryptoUtils.hashPassword(password, salt) else null

      val ref = db.collection("senders").document(uid)
      docPath = ref.path
      val existing = ref.get().await()

      val payload =
        mutableMapOf<String, Any?>(
          "ownerUid" to uid,
          "displayName" to safeName,
          "visibility" to "GLOBAL",
          "status" to SenderStatus.ONLINE.name,
          "networkSource" to source.name,
          "region" to safeRegion,
          "uploadSpeedMbps" to uploadSpeedMbps.coerceAtLeast(0.0),
          "downloadSpeedMbps" to downloadSpeedMbps.coerceAtLeast(0.0),
          "throughputMbps" to uploadSpeedMbps.coerceAtLeast(0.0),
          "pingMs" to pingMs.coerceAtLeast(-1L),
          "networkQuality" to quality.name,
          "quotaBytes" to boundedQuota,
          "usedBytes" to 0L,
          "activeReceivers" to 0L,
          "maxReceivers" to boundedMaxReceivers.toLong(),
          "passwordProtected" to hasPassword,
          "passwordSalt" to salt,
          "passwordHash" to hash,
          "relayEndpoint" to relayEndpoint.trim().ifBlank { "relay.amfreenet.net:1080" }.take(160),
          "lastHeartbeatAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )

      if (existing.exists()) {
        // Preserve createdAt on existing sender doc
        payload["createdAt"] = existing.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
      } else {
        payload["createdAt"] = FieldValue.serverTimestamp()
      }

      @Suppress("UNCHECKED_CAST")
      ref.set(payload.filterValues { it != null } as Map<String, Any>).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateSenderStatus(status: SenderStatus): Result<Unit> {
    var docPath = "senders/${auth.currentUser?.uid ?: "unauthenticated"}"
    return try {
      val uid = requireUserId()
      val ref = db.collection("senders").document(uid)
      docPath = ref.path
      ref.update(
        mapOf(
          "status" to status.name,
          "lastHeartbeatAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun connectToSenderAsReceiver(
    sender: SenderNode,
    receiverDisplayName: String,
    enteredPassword: String?,
  ): Result<SharingSession> {
    val senderPath = "senders/${sender.id}"
    return try {
      val uid = requireUserId()
      require(sender.id.isNotBlank()) { "Invalid Sender ID" }
      require(sender.ownerUid != uid) { "You cannot connect as Receiver to your own active Sender node." }

      // Rate-limit password checks (max 5 failed attempts per 60s)
      val attemptInfo = failedPasswordAttempts[sender.id]
      val nowMs = System.currentTimeMillis()
      if (attemptInfo != null && attemptInfo.first >= 5 && (nowMs - attemptInfo.second) < 60_000L) {
        val waitSec = ((60_000L - (nowMs - attemptInfo.second)) / 1000L).coerceAtLeast(1L)
        return Result.failure(IllegalStateException("Too many incorrect password attempts. Try again in ${waitSec}s."))
      }

      if (sender.passwordProtected) {
        val ok =
          CryptoUtils.verifyPassword(
            password = enteredPassword ?: "",
            saltHex = sender.passwordSalt,
            expectedHashHex = sender.passwordHash,
          )
        if (!ok) {
          val prevCount = if (attemptInfo != null && (nowMs - attemptInfo.second) < 60_000L) attemptInfo.first else 0
          failedPasswordAttempts[sender.id] = (prevCount + 1) to nowMs
          return Result.failure(IllegalArgumentException("Incorrect connection password."))
        }
        failedPasswordAttempts.remove(sender.id)
      }

      val sessionId = "sess_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val senderRef = db.collection("senders").document(sender.id)
      val sessionRef = db.collection("sessions").document(sessionId)

      val safeReceiverName = receiverDisplayName.trim().ifBlank { "AM Receiver" }.take(40)
      var computedAllocMbps = sender.uploadSpeedMbps.coerceAtLeast(1.0)

      db.runTransaction { tx ->
        val snap = tx.get(senderRef)
        val liveNode =
          snap.toObject(SenderNode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: throw IllegalStateException("Sender is no longer available.")

        if (liveNode.parsedStatus == SenderStatus.OFFLINE || liveNode.parsedStatus == SenderStatus.PAUSED) {
          throw IllegalStateException("Sender is currently ${liveNode.parsedStatus.label}.")
        }
        if (liveNode.remainingBytes <= 0L) {
          throw IllegalStateException("Sender's sharing quota has been exhausted.")
        }
        if (liveNode.activeReceivers >= liveNode.maxReceivers) {
          throw IllegalStateException("Full — Maximum users reached.")
        }

        val nextReceivers = liveNode.activeReceivers + 1L
        val nextStatus =
          if (nextReceivers >= liveNode.maxReceivers) SenderStatus.FULL.name else SenderStatus.ONLINE.name
        computedAllocMbps = (liveNode.uploadSpeedMbps.coerceAtLeast(1.0)) / nextReceivers.toDouble()

        tx.update(
          senderRef,
          mapOf(
            "activeReceivers" to nextReceivers,
            "status" to nextStatus,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )

        val sessionPayload =
          mapOf(
            "receiverUid" to uid,
            "senderId" to liveNode.id,
            "senderOwnerUid" to liveNode.ownerUid,
            "senderDisplayName" to liveNode.displayName,
            "receiverDisplayName" to safeReceiverName,
            "memberUids" to listOf(uid, liveNode.ownerUid),
            "status" to SessionStatus.ACTIVE.name,
            "allocatedBandwidthMbps" to computedAllocMbps,
            "bytesUsed" to 0L,
            "pingMs" to liveNode.pingMs,
            "startedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        tx.set(sessionRef, sessionPayload)
      }.await()

      val created =
        SharingSession(
          id = sessionId,
          receiverUid = uid,
          senderId = sender.id,
          senderOwnerUid = sender.ownerUid,
          senderDisplayName = sender.displayName,
          receiverDisplayName = safeReceiverName,
          memberUids = listOf(uid, sender.ownerUid),
          status = SessionStatus.ACTIVE.name,
          allocatedBandwidthMbps = computedAllocMbps,
          bytesUsed = 0L,
          pingMs = sender.pingMs,
        )
      Result.success(created)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, senderPath)
      Result.failure(e)
    }
  }

  suspend fun updateReceiverSessionUsage(
    sessionId: String,
    bytesUsed: Long,
    pingMs: Long,
  ): Result<Unit> {
    val sessionPath = "sessions/$sessionId"
    return try {
      requireUserId()
      if (sessionId.isBlank()) return Result.success(Unit)
      db.collection("sessions").document(sessionId)
        .update(
          mapOf(
            "bytesUsed" to bytesUsed.coerceAtLeast(0L),
            "pingMs" to pingMs.coerceAtLeast(-1L),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, sessionPath)
      Result.failure(e)
    }
  }

  suspend fun disconnectReceiverSession(
    session: SharingSession,
    finalStatus: SessionStatus = SessionStatus.DISCONNECTED,
    finalBytesUsed: Long = session.bytesUsed,
  ): Result<Unit> {
    val sessionPath = "sessions/${session.id}"
    return try {
      requireUserId()
      val sessionRef = db.collection("sessions").document(session.id)
      val senderRef = db.collection("senders").document(session.senderId)

      db.runTransaction { tx ->
        val sSnap = tx.get(senderRef)
        val sessSnap = tx.get(sessionRef)
        val currentSessionStatus = sessSnap.getString("status")
        if (currentSessionStatus == SessionStatus.ACTIVE.name) {
          tx.update(
            sessionRef,
            mapOf(
              "status" to finalStatus.name,
              "bytesUsed" to finalBytesUsed.coerceAtLeast(sessSnap.getLong("bytesUsed") ?: 0L),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        if (sSnap.exists()) {
          val curReceivers = sSnap.getLong("activeReceivers") ?: 0L
          val curUsed = sSnap.getLong("usedBytes") ?: 0L
          val maxRec = sSnap.getLong("maxReceivers") ?: 1L
          val curStatus = sSnap.getString("status") ?: SenderStatus.ONLINE.name
          val nextReceivers = (curReceivers - 1L).coerceAtLeast(0L)
          val nextStatus =
            if (curStatus == SenderStatus.FULL.name && nextReceivers < maxRec) {
              SenderStatus.ONLINE.name
            } else {
              curStatus
            }
          tx.update(
            senderRef,
            mapOf(
              "activeReceivers" to nextReceivers,
              "usedBytes" to (curUsed + finalBytesUsed.coerceAtLeast(0L)),
              "status" to nextStatus,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, sessionPath)
      Result.failure(e)
    }
  }

  suspend fun recordActivityLog(
    mode: ActivityMode,
    peerName: String,
    region: String,
    bytesTransferred: Long,
    durationSeconds: Long,
    avgSpeedMbps: Double,
    avgPingMs: Long,
    status: String = "COMPLETED",
  ): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/activity_logs"
    return try {
      val uid = requireUserId()
      val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val ref = db.collection("users").document(uid).collection("activity_logs").document(logId)
      docPath = ref.path
      ref.set(
        mapOf(
          "userId" to uid,
          "mode" to mode.name,
          "peerName" to peerName.trim().ifBlank { "AM Freenet" }.take(60),
          "region" to region.trim().ifBlank { "Global" }.take(60),
          "bytesTransferred" to bytesTransferred.coerceAtLeast(0L),
          "durationSeconds" to durationSeconds.coerceAtLeast(0L),
          "avgSpeedMbps" to avgSpeedMbps.coerceAtLeast(0.0),
          "avgPingMs" to avgPingMs.coerceAtLeast(-1L),
          "status" to status,
          "createdAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  companion object {
    private const val HEARTBEAT_EXPIRY_SECONDS = 75L
  }
}
