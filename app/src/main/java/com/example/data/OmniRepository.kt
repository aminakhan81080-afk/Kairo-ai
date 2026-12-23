package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class OmniRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing Kairo Vault.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun unwrapListenerError(error: Throwable, uid: String, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, OperationType.LIST, path)
        }
        throw error
    }

    // --- SOUL PROFILE ---
    fun observeSoul(): Flow<SoulProfile> = flow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            emit(SoulProfile())
            return@flow
        }
        val path = "users/$uid/soul/active"
        emitAll(
            userDoc(uid).collection("soul").document("active")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            SoulProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: SoulProfile()
                    } else {
                        SoulProfile()
                    }
                }
                .catch { error -> unwrapListenerError(error, uid, path) }
        )
    }

    suspend fun saveSoul(profile: SoulProfile): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to sync to cloud."))
        var path = "users/$uid/soul/active"
        return try {
            val cleanName = profile.assistantName.trim().take(40).ifBlank { "Kairo" }
            val cleanPrompt = profile.systemPrompt.trim().take(1500)
            val docRef = userDoc(uid).collection("soul").document("active")
            path = docRef.path
            val payload = mapOf(
                "assistantName" to cleanName,
                "tone" to profile.resolvedTone().name,
                "language" to profile.resolvedLanguage().name,
                "systemPrompt" to cleanPrompt,
                "voiceEnabled" to profile.voiceEnabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- REMEMBER VAULT (MEMORIES) ---
    fun observeMemories(): Flow<List<MemoryItem>> = flow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/memories"
        emitAll(
            userDoc(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(compareByDescending<MemoryItem> { it.pinned }.thenByDescending { it.updatedAt?.seconds ?: 0L })
                }
                .catch { error -> unwrapListenerError(error, uid, path) }
        )
    }

    suspend fun addMemory(
        title: String,
        content: String,
        category: MemoryCategory,
        pinned: Boolean = false
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to save cloud memories."))
        var path = "users/$uid/memories"
        return try {
            val cleanTitle = title.trim().take(80)
            val cleanContent = content.trim().take(1000)
            require(cleanTitle.isNotBlank()) { "Memory title cannot be empty." }
            require(cleanContent.isNotBlank()) { "Memory content cannot be empty." }
            val docRef = userDoc(uid).collection("memories").document()
            path = docRef.path
            val payload = mapOf(
                "title" to cleanTitle,
                "content" to cleanContent,
                "category" to category.name,
                "pinned" to pinned,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMemoryPin(memoryId: String, pinned: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to sync changes."))
        var path = "users/$uid/memories/$memoryId"
        return try {
            require(memoryId.isNotBlank()) { "Memory ID required." }
            val docRef = userDoc(uid).collection("memories").document(memoryId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to sync changes."))
        var path = "users/$uid/memories/$memoryId"
        return try {
            require(memoryId.isNotBlank()) { "Memory ID required." }
            val docRef = userDoc(uid).collection("memories").document(memoryId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CONTENT STUDIO CAMPAIGNS ---
    fun observeCampaigns(): Flow<List<ContentCampaign>> = flow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/campaigns"
        emitAll(
            userDoc(uid).collection("campaigns")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ContentCampaign::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> unwrapListenerError(error, uid, path) }
        )
    }

    suspend fun saveCampaign(campaign: ContentCampaign): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to save campaigns to cloud."))
        var path = "users/$uid/campaigns"
        return try {
            val cleanTopic = campaign.topic.trim().take(200).ifBlank { "Creator Campaign" }
            val cleanTitle = campaign.title.trim().take(150).ifBlank { cleanTopic }
            val docRef = userDoc(uid).collection("campaigns").document()
            path = docRef.path
            val payload = mapOf(
                "topic" to cleanTopic,
                "title" to cleanTitle,
                "hook" to campaign.hook.trim().take(300),
                "description" to campaign.description.trim().take(2000),
                "tags" to campaign.tags.map { it.trim() }.filter { it.isNotBlank() }.take(20),
                "hashtags" to campaign.hashtags.map { it.trim() }.filter { it.isNotBlank() }.take(15),
                "scriptOutline" to campaign.scriptOutline.map { it.trim() }.filter { it.isNotBlank() }.take(12),
                "commentReply" to campaign.commentReply.trim().take(500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCampaign(campaignId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to sync changes."))
        var path = "users/$uid/campaigns/$campaignId"
        return try {
            require(campaignId.isNotBlank()) { "Campaign ID required." }
            val docRef = userDoc(uid).collection("campaigns").document(campaignId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- GUARDIAN LOST-PHONE CONFIG ---
    fun observeGuardianConfig(): Flow<GuardianConfig> = flow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            emit(GuardianConfig())
            return@flow
        }
        val path = "users/$uid/guardian/config"
        emitAll(
            userDoc(uid).collection("guardian").document("config")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            GuardianConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: GuardianConfig()
                    } else {
                        GuardianConfig()
                    }
                }
                .catch { error -> unwrapListenerError(error, uid, path) }
        )
    }

    suspend fun saveGuardianConfig(config: GuardianConfig): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to save Guardian settings."))
        var path = "users/$uid/guardian/config"
        return try {
            val cleanPhrase = config.triggerPhrase.trim().take(60).ifBlank { "Help kairo" }
            val docRef = userDoc(uid).collection("guardian").document("config")
            path = docRef.path
            val payload = mapOf(
                "triggerPhrase" to cleanPhrase,
                "contactName" to config.contactName.trim().take(80),
                "contactPhone" to config.contactPhone.trim().take(30),
                "autoSpeakAlert" to config.autoSpeakAlert,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- DEFENSIVE THREAT SCANS ---
    fun observeThreatScans(): Flow<List<ThreatScan>> = flow {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/threats"
        emitAll(
            userDoc(uid).collection("threats")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ThreatScan::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> unwrapListenerError(error, uid, path) }
        )
    }

    suspend fun saveThreatScan(scan: ThreatScan): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to log scans to cloud."))
        var path = "users/$uid/threats"
        return try {
            val docRef = userDoc(uid).collection("threats").document()
            path = docRef.path
            val payload = mapOf(
                "inputSummary" to scan.inputSummary.trim().take(300).ifBlank { "Scanned item" },
                "riskLevel" to scan.resolvedRiskLevel().name,
                "threatScore" to scan.threatScore.coerceIn(0, 100),
                "category" to scan.category.trim().take(80).ifBlank { "Security Analysis" },
                "verdict" to scan.verdict.trim().take(1000).ifBlank { "Analysis complete." },
                "redFlags" to scan.redFlags.map { it.trim() }.filter { it.isNotBlank() }.take(10),
                "safeSteps" to scan.safeSteps.map { it.trim() }.filter { it.isNotBlank() }.take(10),
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteThreatScan(threatId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google in Vault tab to sync changes."))
        var path = "users/$uid/threats/$threatId"
        return try {
            require(threatId.isNotBlank()) { "Threat ID required." }
            val docRef = userDoc(uid).collection("threats").document(threatId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
