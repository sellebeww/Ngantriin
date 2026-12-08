package org.umn.ngantriin.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.umn.ngantriin.core.Outcome
import org.umn.ngantriin.core.runCatchingOutcome
import org.umn.ngantriin.data.local.dao.NotificationDao
import org.umn.ngantriin.data.mapper.toDomain
import org.umn.ngantriin.data.mapper.toEntity
import org.umn.ngantriin.data.remote.datasource.NotificationRemoteDataSource
import org.umn.ngantriin.domain.model.AppNotification
import org.umn.ngantriin.domain.repository.NotificationRepository
import org.umn.ngantriin.work.Outbox
import org.umn.ngantriin.work.PendingAction
import java.io.IOException

class NotificationRepositoryImpl(
    private val remote: NotificationRemoteDataSource,
    private val dao: NotificationDao,
    private val outbox: Outbox
) : NotificationRepository {

    override fun observeNotifications(userId: String): Flow<List<AppNotification>> =
        dao.observeForUser(userId)
            .map { entities -> entities.map { it.toDomain() } }
            .distinctUntilChanged()

    override fun observeUnreadCount(userId: String): Flow<Int> =
        dao.observeUnreadCount(userId).distinctUntilChanged()

    override suspend fun refresh(userId: String): Outcome<Unit> = runCatchingOutcome {
        if (!outbox.flush()) throw IOException()
        val notifications = remote.fetchNotifications(userId)
        if (notifications.isNotEmpty()) dao.upsert(notifications.map { it.toEntity() })
    }

    override suspend fun markRead(notificationId: String): Outcome<Unit> {
        // Lokal dulu supaya badge langsung hilang.
        dao.markRead(notificationId)
        return outbox.write(
            action = PendingAction.MarkNotificationRead(notificationId),
            online = { remote.markRead(notificationId) },
            offline = {}
        )
    }

    override suspend fun markAllRead(userId: String): Outcome<Unit> {
        dao.markAllRead(userId)
        return outbox.write(
            action = PendingAction.MarkAllNotificationsRead(userId),
            online = { remote.markAllRead(userId) },
            offline = {}
        )
    }

    override suspend fun record(notification: AppNotification) {
        dao.upsert(notification.toEntity())
    }
}
