package org.umn.ngantriin.data.remote.demo

import org.umn.ngantriin.domain.model.ProofType
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.umn.ngantriin.data.local.NgantriinDatabase
import org.umn.ngantriin.data.local.prefs.UserPreferencesDataStore
import org.umn.ngantriin.data.remote.dto.RestaurantDto
import org.umn.ngantriin.data.mapper.toDomain
import org.umn.ngantriin.data.mapper.toDto
import org.umn.ngantriin.data.mapper.toEntity
import org.umn.ngantriin.domain.model.ApplicantRole
import org.umn.ngantriin.domain.model.ApplicationDocument
import org.umn.ngantriin.domain.model.ProofDocument
import org.umn.ngantriin.domain.model.RestaurantApplication
import org.umn.ngantriin.domain.model.VerificationStatus
import org.umn.ngantriin.domain.model.QueueEntry
import org.umn.ngantriin.domain.model.QueueMath
import org.umn.ngantriin.domain.model.QueuePosition
import org.umn.ngantriin.domain.model.QueueStats
import org.umn.ngantriin.domain.model.QueueStatus
import org.umn.ngantriin.domain.model.Restaurant
import org.umn.ngantriin.domain.model.RestaurantRegistration
import org.umn.ngantriin.domain.model.RestaurantSettings
import org.umn.ngantriin.domain.model.Review
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Pengganti in-process untuk proyek Supabase, dipakai saat kredensial
 * belum diatur supaya aplikasi bisa jalan penuh setelah checkout baru.
 *
 * Ini bukan jalan pintas di luar backend asli. Aturannya sama dengan
 * fungsi SQL: nomor tiket dari server, satu antrean aktif per pelanggan,
 * tabel transisi antrean, jendela check-in beserta kedaluwarsanya, check-in
 * lebih awal langsung ke TABLE_READY kalau sudah dipanggil. Notifikasi
 * perubahan lewat kontrak Flow yang sama dengan Supabase Realtime. Menukar
 * keduanya tidak mengubah apa pun di atas data source.
 *
 * State dicerminkan ke Room supaya antrean demo bertahan setelah restart.
 */
class DemoBackend(
    private val database: NgantriinDatabase,
    private val preferences: UserPreferencesDataStore
) {

    private val mutex = Mutex()
    private var hydrated = false

    private val restaurants = LinkedHashMap<String, Restaurant>()
    private val queues = LinkedHashMap<String, QueueEntry>()
    private val reviews = LinkedHashMap<String, Review>()
    private val lastIssuedSequence = HashMap<String, Int>()

    /** `userId|restaurantId`: siapa boleh mengelola restoran mana. Tidak ada jalur akses lain. */
    private val staffMemberships = LinkedHashSet<String>()

    /** restaurantId -> siapa yang mengajukan dan berkas bukti apa yang dikirim (`restaurant_documents`). */
    private val applicationRecords = LinkedHashMap<String, DemoApplication>()

    /** Restoran yang pengaturannya sudah diubah, disimpan utuh supaya bertahan setelah restart. */
    private val editedIds = LinkedHashSet<String>()

    private val _changes = MutableSharedFlow<Change>(extraBufferCapacity = 64)

    /** Meniru apa yang akan dipublikasikan Supabase Realtime. */
    val changes: SharedFlow<Change> = _changes

    data class Change(val restaurantId: String?, val userIds: Set<String>)

    /** Berkas bukti yang sudah tersimpan di perangkat, [uri] adalah tempat reviewer membukanya. */
    class ProofFile(val type: ProofType, val uri: String)

    // -------------------------------------------------------------------------
    // Hydration
    // -------------------------------------------------------------------------

    suspend fun ensureReady() {
        if (hydrated) return
        mutex.withLock {
            if (hydrated) return
            val dao = database.restaurantDao()
            val cachedRestaurants = DemoSeed.RESTAURANTS.mapNotNull { seed ->
                dao.findById(seed.id)?.toDomain()
            }

            if (cachedRestaurants.size == DemoSeed.RESTAURANTS.size) {
                cachedRestaurants.forEach { restaurants[it.id] = it }
            } else {
                DemoSeed.RESTAURANTS.forEach { restaurants[it.id] = it }
                database.restaurantDao().upsertRestaurants(restaurants.values.map { it.toEntity() })
            }

            applyRegistry()

            database.reviewDao().all().forEach { reviews[it.id] = it.toDomain() }
            reviews.values.map { it.restaurantId }.distinct()
                .filter { it in restaurants }
                .forEach { recomputeRating(it) }

            restaurants.keys.forEach { restaurantId ->
                val cached = database.queueDao().findAllForRestaurant(restaurantId)
                if (cached.isEmpty()) {
                    DemoSeed.seedQueue(restaurants.getValue(restaurantId)).forEach {
                        queues[it.id] = it
                    }
                } else {
                    cached.forEach { entity -> queues[entity.id] = entity.toDomain() }
                }
            }

            restaurants.keys.forEach { id ->
                lastIssuedSequence[id] = queues.values
                    .filter { it.restaurantId == id }
                    .maxOfOrNull { it.ticketSequence } ?: 0
            }

            database.queueDao().upsert(queues.values.map { it.toEntity() })
            hydrated = true
        }
    }

    /**
     * Restoran yang didaftarkan staf, siapa mengelola apa, dan restoran contoh
     * mana yang dijeda. Disimpan di preferences karena Room hanya menyimpan
     * katalog aktif dan akan melupakan restoran yang dijeda.
     */
    private suspend fun applyRegistry() {
        val saved = preferences.demoRestaurantsJson.first()
            ?.let { runCatching { json.decodeFromString<DemoRegistry>(it) }.getOrNull() }
        saved?.registered?.forEach { restaurants[it.id] = it.toDomain() }
        saved?.applications?.forEach { applicationRecords[it.restaurantId] = it }
        saved?.edited?.forEach {
            restaurants[it.id] = it.toDomain()
            editedIds += it.id
        }
        saved?.pausedSeedIds?.forEach { id ->
            restaurants[id]?.let { restaurants[id] = it.copy(isActive = false) }
        }

        DemoSeed.STAFF_ACCOUNTS.forEach { (email, restaurantId) ->
            staffMemberships += "${DemoSeed.demoUserId(email)}|$restaurantId"
        }
        staffMemberships += preferences.demoStaffMemberships.first()

        // Room adalah katalog pelanggan: hanya restoran aktif.
        database.restaurantDao().upsertRestaurants(
            restaurants.values.filter { it.isActive }.map { it.toEntity() }
        )
    }

    private suspend fun persistRegistry() {
        val seedIds = DemoSeed.RESTAURANTS.map { it.id }.toSet()
        val registry = DemoRegistry(
            registered = restaurants.values.filter { it.id !in seedIds }.map { it.toDto() },
            pausedSeedIds = restaurants.values.filter { it.id in seedIds && !it.isActive }.map { it.id },
            applications = applicationRecords.values.toList(),
            edited = editedIds.mapNotNull { restaurants[it]?.toDto() }
        )
        preferences.setDemoRestaurantsJson(json.encodeToString(registry))
    }

    @Serializable
    private data class DemoRegistry(
        val registered: List<RestaurantDto> = emptyList(),
        val pausedSeedIds: List<String> = emptyList(),
        val applications: List<DemoApplication> = emptyList(),
        val edited: List<RestaurantDto> = emptyList()
    )

    @Serializable
    private data class DemoApplication(
        val restaurantId: String,
        val applicantId: String,
        val applicantName: String,
        val applicantEmail: String,
        val contactPhone: String,
        val applicantRole: String,
        val submittedAt: String,
        val documents: List<DemoDocument> = emptyList()
    )

    @Serializable
    private data class DemoDocument(
        val id: String,
        val type: String,
        val uri: String,
        val round: Int,
        val createdAt: String
    )

    // -------------------------------------------------------------------------
    // Reads
    // -------------------------------------------------------------------------

    /** Katalog pelanggan: hanya restoran yang disetujui, yang dijeda tidak ditampilkan. */
    suspend fun allRestaurants(): List<Restaurant> {
        ensureReady()
        return restaurants.values.filter { it.isActive && it.isApproved }.sortedBy { it.name }
    }

    /** Seperti `is_restaurant_staff()`: tautan baru berlaku setelah restoran disetujui. */
    suspend fun isStaff(userId: String, restaurantId: String): Boolean {
        ensureReady()
        return "$userId|$restaurantId" in staffMemberships && restaurants[restaurantId]?.isApproved == true
    }

    /** Semua restoran yang dikelola akun ini, termasuk yang dijeda. */
    suspend fun managedRestaurants(userId: String): List<Restaurant> {
        ensureReady()
        return restaurants.values
            .filter { "$userId|${it.id}" in staffMemberships }
            .sortedBy { it.name }
    }

    /** Restoran yang belum ditinjau hanya terlihat oleh pengajunya, seperti policy RLS di `restaurants`. */
    suspend fun restaurant(id: String, viewerId: String? = null): Restaurant {
        ensureReady()
        val venue = restaurants[id] ?: error("RESTAURANT_NOT_FOUND")
        if (!venue.isApproved && (viewerId == null || "$viewerId|$id" !in staffMemberships)) {
            error("RESTAURANT_NOT_FOUND")
        }
        return venue
    }

    suspend fun allStats(): List<QueueStats> {
        ensureReady()
        val listed = restaurants.values.filter { it.isActive }.map { it.id }
        listed.forEach { expireOverdue(it) }
        return listed.map { statsFor(it) }
    }

    suspend fun stats(restaurantId: String): QueueStats {
        ensureReady()
        expireOverdue(restaurantId)
        return statsFor(restaurantId)
    }

    suspend fun queue(queueId: String): QueueEntry {
        ensureReady()
        return queues[queueId] ?: error("QUEUE_NOT_FOUND")
    }

    suspend fun activeQueueFor(userId: String): QueueEntry? {
        ensureReady()
        return queues.values
            .filter { it.userId == userId && it.status.isActive }
            .maxByOrNull { it.joinedAt }
    }

    suspend fun historyFor(userId: String): List<QueueEntry> {
        ensureReady()
        return queues.values.filter { it.userId == userId }.sortedByDescending { it.joinedAt }
    }

    suspend fun queueFor(restaurantId: String): List<QueueEntry> {
        ensureReady()
        expireOverdue(restaurantId)
        return queues.values
            .filter { it.restaurantId == restaurantId }
            .sortedBy { it.ticketSequence }
    }

    suspend fun position(queueId: String): QueuePosition {
        ensureReady()
        queues[queueId]?.let { expireOverdue(it.restaurantId) }
        val entry = queues[queueId] ?: error("QUEUE_NOT_FOUND")
        val restaurant = restaurants.getValue(entry.restaurantId)
        val live = queues.values.filter { it.restaurantId == entry.restaurantId }
        val ahead = QueueMath.peopleAhead(live, entry.ticketSequence)
        return QueuePosition(
            peopleAhead = ahead,
            position = ahead + 1,
            estimatedWaitMinutes = QueueMath.estimatedWaitMinutes(
                ahead,
                QueueMath.effectiveServiceMinutes(live, restaurant.averageServiceMinutes)
            ),
            currentServingNumber = QueueMath.currentServing(live)?.queueNumber,
            waitingCount = QueueMath.waitingCount(live)
        )
    }

    suspend fun reviewsFor(restaurantId: String): List<Review> {
        ensureReady()
        return reviews.values
            .filter { it.restaurantId == restaurantId }
            .sortedByDescending { it.createdAt }
    }

    suspend fun reviewForQueue(queueId: String): Review? {
        ensureReady()
        return reviews.values.firstOrNull { it.queueId == queueId }
    }

    suspend fun reviewsByUser(userId: String): List<Review> {
        ensureReady()
        return reviews.values.filter { it.userId == userId }.sortedByDescending { it.createdAt }
    }

    // -------------------------------------------------------------------------
    // Penulisan, mencerminkan 0012_check_in_window_and_table_ready.sql
    // -------------------------------------------------------------------------

    suspend fun joinQueue(
        userId: String,
        restaurantId: String,
        partySize: Int,
        note: String?
    ): QueueEntry = mutate(restaurantId, userId) {
        val restaurant = restaurants[restaurantId] ?: error("RESTAURANT_NOT_FOUND")
        if (!restaurant.isActive || !restaurant.isAcceptingQueue()) error("RESTAURANT_CLOSED")
        if (partySize > restaurant.maxPartySize) error("INVALID_PARTY_SIZE")
        if (restaurant.hasAvailableSeats) error("SEATS_AVAILABLE")
        if (queues.values.any { it.userId == userId && it.status.isActive }) error("ALREADY_IN_QUEUE")
        val recentlyCancelled = queues.values.any {
            it.userId == userId && it.restaurantId == restaurantId &&
                it.status == QueueStatus.CANCELLED &&
                it.cancelledAt?.isAfter(Instant.now().minusSeconds(JOIN_COOLDOWN_SECONDS)) == true
        }
        if (recentlyCancelled) error("JOIN_COOLDOWN")

        val live = queues.values.filter { it.restaurantId == restaurantId }
        if (QueueMath.waitingCount(live) >= restaurant.queueCapacity) error("QUEUE_FULL")

        val sequence = (lastIssuedSequence[restaurantId] ?: 0) + 1
        lastIssuedSequence[restaurantId] = sequence

        QueueEntry(
            id = UUID.randomUUID().toString(),
            restaurantId = restaurantId,
            userId = userId,
            queueNumber = "${restaurant.queuePrefix}-${sequence.toString().padStart(3, '0')}",
            ticketSequence = sequence,
            partySize = partySize.coerceAtLeast(1),
            status = QueueStatus.WAITING,
            note = note?.takeIf { it.isNotBlank() },
            joinedAt = Instant.now()
        ).also { queues[it.id] = it }
    }

    /** Mencerminkan `defer_queue`. */
    suspend fun deferQueue(userId: String, queueId: String): QueueEntry {
        val restaurantId = queue(queueId).restaurantId
        return mutate(restaurantId, userId) {
            val mine = queues[queueId]?.takeIf { it.userId == userId } ?: error("QUEUE_NOT_FOUND")
            val behind = queues.values
                .filter {
                    it.restaurantId == restaurantId && it.isWaitingToBeCalled &&
                        it.ticketSequence > mine.ticketSequence
                }
                .sortedBy { it.ticketSequence }
                .take(QueueMath.DEFER_PLACES)
            if (!mine.canDefer || behind.isEmpty()) error("DEFER_NOT_ALLOWED")
            var free = mine.ticketSequence
            behind.forEach {
                queues[it.id] = it.copy(ticketSequence = free)
                free = it.ticketSequence
            }
            mine.copy(ticketSequence = free, deferredAt = Instant.now()).also { queues[it.id] = it }
        }
    }

    /** Mencerminkan `staff_add_walk_in`. */
    suspend fun addWalkIn(
        restaurantId: String,
        partySize: Int,
        clientRef: String = UUID.randomUUID().toString()
    ): QueueEntry = mutate(restaurantId, "") {
        val restaurant = restaurants[restaurantId] ?: error("RESTAURANT_NOT_FOUND")
        if (partySize !in 1..20) error("INVALID_PARTY_SIZE")
        if (!restaurant.isActive) error("RESTAURANT_CLOSED")
        val sequence = (lastIssuedSequence[restaurantId] ?: 0) + 1
        lastIssuedSequence[restaurantId] = sequence
        val now = Instant.now()
        QueueEntry(
            id = clientRef,
            restaurantId = restaurantId,
            userId = "",
            queueNumber = "${restaurant.queuePrefix}-${sequence.toString().padStart(3, '0')}",
            ticketSequence = sequence,
            partySize = partySize,
            status = QueueStatus.CHECKED_IN,
            joinedAt = now,
            checkedInAt = now
        ).also { queues[it.id] = it }
    }

    suspend fun cancelQueue(userId: String, queueId: String): QueueEntry {
        val existing = queue(queueId)
        if (existing.userId != userId) error("QUEUE_NOT_FOUND")
        if (!existing.status.canTransitionTo(QueueStatus.CANCELLED)) error("QUEUE_NOT_CANCELLABLE")
        return transition(existing, QueueStatus.CANCELLED)
    }

    suspend fun checkIn(userId: String, queueId: String, photoUrl: String): QueueEntry {
        if (photoUrl.isBlank()) error("PHOTO_REQUIRED")
        val existing = queue(queueId)
        if (existing.userId != userId) error("QUEUE_NOT_FOUND")
        if (existing.isCheckInOverdue()) error("CHECK_IN_EXPIRED")
        if (!existing.status.allowsCheckIn) error("CHECK_IN_NOT_ALLOWED")

        return transition(existing, QueueStatus.CHECKED_IN, checkInPhotoUrl = photoUrl)
    }

    suspend fun callNext(restaurantId: String): QueueEntry {
        ensureReady()
        expireOverdue(restaurantId)
        val next = QueueMath.nextToCall(queues.values.filter { it.restaurantId == restaurantId })
            ?: error("QUEUE_EMPTY")
        // Sudah di restoran: tidak ada yang ditunggu, giliran meja berikutnya.
        val target = if (next.status == QueueStatus.CHECKED_IN) {
            QueueStatus.TABLE_READY
        } else {
            QueueStatus.CALLED
        }
        return transition(next, target)
    }

    /** Mencerminkan `expire_overdue_queues`: CALLED yang lewat batas -> EXPIRED. */
    suspend fun expireOverdue(restaurantId: String) {
        ensureReady()
        val now = Instant.now()
        val overdue = queues.values.filter {
            it.restaurantId == restaurantId && it.status == QueueStatus.CALLED &&
                it.checkInDeadline?.let { deadline -> !deadline.isAfter(now) } == true
        }
        overdue.forEach { transition(it, QueueStatus.EXPIRED) }
    }

    suspend fun updateStatus(queueId: String, status: QueueStatus): QueueEntry =
        transition(queue(queueId), status)

    /**
     * Mencerminkan `register_restaurant`: restoran dibuat PENDING_VERIFICATION dan
     * belum tampil, tetap begitu sampai admin menyetujui ([reviewRestaurant]).
     */
    suspend fun registerRestaurant(
        userId: String,
        registration: RestaurantRegistration,
        imageUrl: String?,
        proofs: List<ProofFile>,
        applicantName: String,
        applicantEmail: String
    ): Restaurant {
        ensureReady()
        if (DemoSeed.isAdminId(userId)) error("ADMIN_CANNOT_REGISTER")
        val name = registration.name.trim()
        val valid = name.length in 2..80 &&
            registration.address.trim().length >= 5 &&
            registration.category.isNotBlank() &&
            registration.latitude in -90.0..90.0 && registration.longitude in -180.0..180.0 &&
            registration.averageServiceMinutes in 1..60 &&
            registration.queueCapacity in 1..500 &&
            registration.contactPhone.filter { it.isDigit() }.length in 8..15
        if (!valid) error("INVALID_RESTAURANT")
        if (!hasValidProof(registration.documents)) error("PROOF_REQUIRED")

        val created = mutex.withLock {
            val owned = staffMemberships.count { it.startsWith("$userId|") && it.substringAfter('|') !in SEED_IDS }
            if (owned >= MAX_REGISTERED_PER_USER) error("TOO_MANY_RESTAURANTS")
            // Satu pengajuan dalam satu waktu, seperti di database.
            val hasPending = restaurants.values.any {
                it.verificationStatus == VerificationStatus.PENDING_VERIFICATION &&
                    "$userId|${it.id}" in staffMemberships
            }
            if (hasPending) error("APPLICATION_PENDING")

            Restaurant(
                id = UUID.randomUUID().toString(),
                name = name,
                description = registration.description.trim(),
                category = registration.category.trim(),
                address = registration.address.trim(),
                latitude = registration.latitude,
                longitude = registration.longitude,
                imageUrl = imageUrl,
                rating = 0.0,
                ratingCount = 0,
                openingTime = registration.openingTime,
                closingTime = registration.closingTime,
                isOpen = true,
                averageServiceMinutes = registration.averageServiceMinutes,
                queuePrefix = name.firstOrNull { it in 'A'..'Z' || it in 'a'..'z' }
                    ?.uppercaseChar()?.toString() ?: "A",
                queueCapacity = registration.queueCapacity,
                checkInRadiusMeters = 150,
                isActive = false,
                verificationStatus = VerificationStatus.PENDING_VERIFICATION
            ).also {
                restaurants[it.id] = it
                lastIssuedSequence[it.id] = 0
                staffMemberships += "$userId|${it.id}"
                preferences.addDemoStaffMembership(userId, it.id)
                val now = Instant.now().toString()
                applicationRecords[it.id] = DemoApplication(
                    restaurantId = it.id,
                    applicantId = userId,
                    applicantName = applicantName,
                    applicantEmail = applicantEmail,
                    contactPhone = registration.contactPhone.filter { c -> c.isDigit() },
                    applicantRole = registration.applicantRole.name,
                    submittedAt = now,
                    documents = proofs.map { proof -> proofRecord(proof, 1, now) }
                )
                persistRegistry()
                // Room hanya menyimpan katalog, pengajuan tidak termasuk.
            }
        }
        emitChange(null, emptySet())
        return created
    }

    /** Mencerminkan `resubmit_restaurant`: pengajuan REJECTED kembali ke review. */
    suspend fun resubmitRestaurant(
        userId: String,
        restaurantId: String,
        contactPhone: String,
        applicantRole: ApplicantRole,
        documents: List<ProofDocument>,
        proofs: List<ProofFile>
    ): Restaurant {
        ensureReady()
        val phone = contactPhone.filter { it.isDigit() }
        if (phone.length !in 8..15) error("INVALID_RESTAURANT")
        if (!hasValidProof(documents)) error("PROOF_REQUIRED")

        val updated = mutex.withLock {
            val venue = restaurants[restaurantId]
            val record = applicationRecords[restaurantId]
            if (venue == null || record == null || "$userId|$restaurantId" !in staffMemberships ||
                venue.verificationStatus != VerificationStatus.REJECTED
            ) {
                error("NOT_RESUBMITTABLE")
            }
            val now = Instant.now().toString()
            val round = (record.documents.maxOfOrNull { it.round } ?: 0) + 1
            applicationRecords[restaurantId] = record.copy(
                contactPhone = phone,
                applicantRole = applicantRole.name,
                submittedAt = now,
                documents = record.documents + proofs.map { proof -> proofRecord(proof, round, now) }
            )
            venue.copy(verificationStatus = VerificationStatus.PENDING_VERIFICATION, verificationNote = null)
                .also {
                    restaurants[restaurantId] = it
                    persistRegistry()
                }
        }
        emitChange(null, emptySet())
        return updated
    }

    /**
     * Mencerminkan `admin_review_restaurant`: hanya admin, hanya pengajuan PENDING,
     * dan menolak wajib pakai alasan. Menyetujui menampilkan restoran.
     */
    suspend fun reviewRestaurant(adminId: String, restaurantId: String, approve: Boolean, note: String?) {
        ensureReady()
        requireAdmin(adminId)
        mutex.withLock {
            val venue = restaurants[restaurantId] ?: error("NO_SUCH_RESTAURANT")
            if (venue.verificationStatus != VerificationStatus.PENDING_VERIFICATION) error("NOT_PENDING")
            val hasLicense = applicationRecords[restaurantId]?.documents
                ?.any { it.type == ProofType.BUSINESS_LICENSE.name } == true
            if (approve && !hasLicense) error("PROOF_REQUIRED")
            val reason = note?.trim().orEmpty()
            if (!approve && reason.isEmpty()) error("REJECTION_NOTE_REQUIRED")

            venue.copy(
                verificationStatus = if (approve) VerificationStatus.APPROVED else VerificationStatus.REJECTED,
                verificationNote = if (approve) null else reason,
                isActive = approve
            ).also {
                restaurants[restaurantId] = it
                persistRegistry()
                if (approve) database.restaurantDao().upsertRestaurants(listOf(it.toEntity()))
            }
        }
        emitChange(null, emptySet())
    }

    /** Mencerminkan `admin_list_applications`: yang pending terlama dulu, sisanya terbaru dulu. */
    suspend fun listApplications(adminId: String, status: VerificationStatus): List<RestaurantApplication> {
        ensureReady()
        requireAdmin(adminId)
        val rows = applicationRecords.values.mapNotNull { record ->
            val venue = restaurants[record.restaurantId]?.takeIf { it.verificationStatus == status }
                ?: return@mapNotNull null
            val newest = record.documents.maxOfOrNull { it.round }
            RestaurantApplication(
                restaurantId = venue.id,
                name = venue.name,
                address = venue.address,
                category = venue.category,
                description = venue.description,
                imageUrl = venue.imageUrl,
                status = venue.verificationStatus,
                note = venue.verificationNote,
                applicantName = record.applicantName,
                applicantEmail = record.applicantEmail,
                contactPhone = record.contactPhone,
                applicantRole = ApplicantRole.entries.firstOrNull { it.name == record.applicantRole },
                documentCount = record.documents.count { it.round == newest },
                submittedAt = runCatching { Instant.parse(record.submittedAt) }.getOrNull()
            )
        }
        return if (status == VerificationStatus.PENDING_VERIFICATION) {
            rows.sortedBy { it.submittedAt }
        } else {
            rows.sortedByDescending { it.submittedAt }
        }
    }

    /** Mencerminkan `admin_application_documents`: kiriman terbaru dulu. */
    suspend fun applicationDocuments(adminId: String, restaurantId: String): List<ApplicationDocument> {
        ensureReady()
        requireAdmin(adminId)
        return applicationRecords[restaurantId]?.documents.orEmpty()
            .sortedByDescending { it.round }
            .map { doc ->
                ApplicationDocument(
                    id = doc.id,
                    type = ProofType.entries.firstOrNull { it.name == doc.type } ?: ProofType.OWNERSHIP_PROOF,
                    path = doc.uri,
                    round = doc.round,
                    uploadedAt = runCatching { Instant.parse(doc.createdAt) }.getOrNull()
                )
            }
    }

    private fun requireAdmin(userId: String) {
        if (!DemoSeed.isAdminId(userId)) error("NOT_ADMIN")
    }

    /** Aturan sama dengan SQL: minimal satu dokumen usaha, dan semua berkas harus terbaca. */
    private fun hasValidProof(documents: List<ProofDocument>): Boolean =
        documents.any { it.type == ProofType.BUSINESS_LICENSE } && documents.all { it.isValid }

    private fun proofRecord(proof: ProofFile, round: Int, createdAt: String) =
        DemoDocument(UUID.randomUUID().toString(), proof.type.name, proof.uri, round, createdAt)

    /** Jeda atau lanjutkan restoran, hanya stafnya sendiri yang boleh. */
    suspend fun setRestaurantActive(userId: String, restaurantId: String, active: Boolean): Restaurant {
        ensureReady()
        if (!isStaff(userId, restaurantId)) error("NOT_RESTAURANT_STAFF")
        val updated = mutex.withLock {
            val venue = restaurants[restaurantId] ?: error("RESTAURANT_NOT_FOUND")
            venue.copy(isActive = active).also {
                restaurants[restaurantId] = it
                persistRegistry()
                if (active) database.restaurantDao().upsertRestaurants(listOf(it.toEntity()))
            }
        }
        emitChange(null, emptySet())
        return updated
    }

    /** Mencerminkan `update_restaurant_settings` (0026). */
    suspend fun updateSettings(
        userId: String,
        restaurantId: String,
        settings: RestaurantSettings,
        imageUrl: String?
    ): Restaurant {
        ensureReady()
        if (!DemoSeed.isAdminId(userId) && !isStaff(userId, restaurantId)) error("NOT_RESTAURANT_STAFF")
        if (!settings.isValid) error("INVALID_SETTINGS")
        val updated = mutex.withLock {
            val venue = restaurants[restaurantId]?.takeIf { it.isApproved } ?: error("RESTAURANT_NOT_FOUND")
            settings.applyTo(venue).copy(imageUrl = imageUrl ?: venue.imageUrl).also {
                restaurants[restaurantId] = it
                editedIds += restaurantId
                persistRegistry()
                database.restaurantDao().upsertRestaurants(listOf(it.toEntity()))
            }
        }
        emitChange(restaurantId, affectedUsers(restaurantId))
        return updated
    }

    suspend fun submitReview(
        userId: String,
        queueId: String,
        restaurantId: String,
        rating: Int,
        comment: String
    ): Review {
        val entry = queue(queueId)
        if (entry.userId != userId || entry.status != QueueStatus.COMPLETED) {
            error("REVIEW_NOT_ALLOWED")
        }
        if (reviews.values.any { it.queueId == queueId }) error("REVIEW_EXISTS")
        val review = Review(
            id = UUID.randomUUID().toString(),
            restaurantId = restaurantId,
            userId = userId,
            queueId = queueId,
            rating = rating.coerceIn(1, 5),
            comment = comment.trim(),
            createdAt = Instant.now()
        )
        mutex.withLock {
            reviews[review.id] = review
            recomputeRating(restaurantId)
            database.reviewDao().upsert(review.toEntity())
        }
        emitChange(restaurantId, setOf(userId))
        return review
    }

    suspend fun updateReview(reviewId: String, rating: Int, comment: String): Review {
        ensureReady()
        val existing = reviews[reviewId] ?: error("REVIEW_NOT_FOUND")
        val updated = existing.copy(rating = rating.coerceIn(1, 5), comment = comment.trim())
        mutex.withLock {
            reviews[reviewId] = updated
            recomputeRating(existing.restaurantId)
            database.reviewDao().upsert(updated.toEntity())
        }
        emitChange(existing.restaurantId, setOf(existing.userId))
        return updated
    }

    suspend fun deleteReview(queueId: String) {
        ensureReady()
        val existing = reviews.values.firstOrNull { it.queueId == queueId } ?: return
        mutex.withLock {
            reviews.remove(existing.id)
            recomputeRating(existing.restaurantId)
            database.reviewDao().deleteByQueue(queueId)
        }
        emitChange(existing.restaurantId, setOf(existing.userId))
    }

    private suspend fun recomputeRating(restaurantId: String) {
        val venue = restaurants.getValue(restaurantId)
        val venueReviews = reviews.values.filter { it.restaurantId == restaurantId }
        restaurants[restaurantId] = venue.copy(
            rating = if (venueReviews.isEmpty()) 0.0 else venueReviews.map { it.rating }.average(),
            ratingCount = venueReviews.size
        )
        database.restaurantDao().upsertRestaurants(listOf(restaurants.getValue(restaurantId).toEntity()))
        persistRegistry()
    }

    // -------------------------------------------------------------------------
    // Internal
    // -------------------------------------------------------------------------

    private suspend fun transition(
        entry: QueueEntry,
        next: QueueStatus,
        checkInPhotoUrl: String? = null
    ): QueueEntry {
        if (!entry.status.canTransitionTo(next)) {
            error("ILLEGAL_TRANSITION: ${entry.status} -> $next")
        }
        val now = Instant.now()
        val window = restaurants[entry.restaurantId]?.checkInWindowMinutes
            ?: QueueMath.DEFAULT_CHECK_IN_WINDOW_MINUTES
        val updated = entry.copy(
            status = next,
            calledAt = when (next) {
                QueueStatus.CALLED -> now
                QueueStatus.TABLE_READY -> entry.calledAt ?: now
                else -> entry.calledAt
            },
            checkInDeadline = if (next == QueueStatus.CALLED) {
                now.plus(Duration.ofMinutes(window.toLong()))
            } else {
                entry.checkInDeadline
            },
            checkedInAt = if (next == QueueStatus.CHECKED_IN) now else entry.checkedInAt,
            tableReadyAt = if (next == QueueStatus.TABLE_READY) now else entry.tableReadyAt,
            completedAt = if (next == QueueStatus.COMPLETED) now else entry.completedAt,
            cancelledAt = if (next == QueueStatus.CANCELLED) now else entry.cancelledAt,
            expiredAt = if (next == QueueStatus.EXPIRED) now else entry.expiredAt,
            checkInPhotoUrl = checkInPhotoUrl ?: entry.checkInPhotoUrl
        )
        return mutate(entry.restaurantId, entry.userId) { updated.also { queues[it.id] = it } }
    }

    /**
     * Menjalankan [block] di dalam lock, menyimpan tiket hasilnya dan menerbitkan
     * satu event perubahan, bentuknya sama dengan hasil trigger Postgres plus Realtime.
     */
    private suspend fun mutate(
        restaurantId: String,
        userId: String,
        block: suspend () -> QueueEntry
    ): QueueEntry {
        ensureReady()
        val result = mutex.withLock {
            val entry = block()
            promoteAlmostThere(restaurantId)
            database.queueDao().upsert(
                queues.values.filter { it.restaurantId == restaurantId }.map { it.toEntity() }
            )
            entry
        }
        emitChange(restaurantId, affectedUsers(restaurantId) + userId)
        return result
    }

    /** Tiket di barisan depan pindah ke ALMOST_THERE dengan sendirinya. */
    private fun promoteAlmostThere(restaurantId: String) {
        val live = queues.values.filter { it.restaurantId == restaurantId }
        live.filter { it.status == QueueStatus.WAITING }.forEach { entry ->
            val ahead = QueueMath.peopleAhead(live, entry.ticketSequence)
            if (ahead <= QueueMath.ALMOST_THERE_THRESHOLD) {
                queues[entry.id] = entry.copy(status = QueueStatus.ALMOST_THERE)
            }
        }
    }

    private companion object {
        const val JOIN_COOLDOWN_SECONDS = 60L
        const val MAX_REGISTERED_PER_USER = 5
        val SEED_IDS = DemoSeed.RESTAURANTS.map { it.id }.toSet()
        val json = Json { ignoreUnknownKeys = true }
    }

    private fun affectedUsers(restaurantId: String): Set<String> =
        queues.values.filter { it.restaurantId == restaurantId }.map { it.userId }.toSet()

    private fun emitChange(restaurantId: String?, userIds: Set<String>) {
        _changes.tryEmit(Change(restaurantId, userIds))
    }

    private fun statsFor(restaurantId: String): QueueStats {
        val restaurant = restaurants[restaurantId] ?: return QueueStats.empty(restaurantId)
        val live = queues.values.filter { it.restaurantId == restaurantId }
        val serving = QueueMath.currentServing(live)
        val waiting = QueueMath.waitingCount(live)
        return QueueStats(
            restaurantId = restaurantId,
            currentServingNumber = serving?.queueNumber,
            currentServingSequence = serving?.ticketSequence ?: 0,
            waitingCount = waiting,
            estimatedWaitMinutes = QueueMath.estimatedWaitForNewGroup(
                live,
                QueueMath.effectiveServiceMinutes(live, restaurant.averageServiceMinutes)
            ),
            updatedAt = Instant.now()
        )
    }
}
