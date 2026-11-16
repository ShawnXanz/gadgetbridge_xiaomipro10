/*  Copyright (C) 2026 José Rebelo, Dany Mestas

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.externalservices.endurain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.RemoteLookup
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.RemoteOp
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.RemoteRelocation
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.TrackUpdateResult
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.UploadCapabilities
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.WorkoutPayloadFormat
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.WorkoutUploadStore
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.WorkoutUploadTarget
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.WorkoutUploader
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummary
import nodomain.freeyourgadget.gadgetbridge.entities.WorkoutUpload
import nodomain.freeyourgadget.gadgetbridge.externalservices.AuthStyle
import nodomain.freeyourgadget.gadgetbridge.externalservices.ExternalServiceCalls
import nodomain.freeyourgadget.gadgetbridge.externalservices.ExternalServiceTokenRefreshWorker
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils
import nodomain.freeyourgadget.gadgetbridge.util.GBPrefs
import org.slf4j.LoggerFactory
import java.io.File

object EndurainService : WorkoutUploadTarget {
    override val id = "endurain"
    override val nameRes = R.string.service_name_endurain
    override val authStyle = AuthStyle.LOGIN

    override val service = WorkoutUploadStore.SERVICE_ENDURAIN

    override val capabilities = UploadCapabilities(
        // A FIT can be synthesized from the summary alone, so a trackless workout still uploads.
        formats = listOf(WorkoutPayloadFormat.FIT),
        // No endpoint replaces an activity's track, so changing one means delete plus re-upload,
        // which gives the activity a new id. See updateTrack.
        activity = setOf(RemoteOp.CREATE, RemoteOp.REPLACE, RemoteOp.DELETE),
        metadata = setOf(RemoteOp.UPDATE),
        // Media is listed, deleted and uploaded, so a photo changes by way of a new media entry.
        media = setOf(RemoteOp.CREATE, RemoteOp.REPLACE, RemoteOp.DELETE)
    )

    /**
     * Version the server reported when it was last asked, and that server's address, for the
     * settings summary. Kept here rather than on a screen so it survives the screen being closed
     * and reopened.
     */
    @Volatile
    private var serverVersion: Pair<String, String>? = null

    override fun isLoggedIn(context: Context) =
        serverUrl() != null && EndurainTokenManager(context).isLoggedIn()

    override fun statusSummary(context: Context): CharSequence {
        val server = serverUrl()
        val tokenManager = EndurainTokenManager(context)
        var summary = if (tokenManager.isLoggedIn() && server != null) {
            context.getString(
                R.string.service_logged_in_refresh_token,
                server,
                DateTimeUtils.parseTimeStamp(tokenManager.getRefreshTokenExpiresAt())
            )
        } else {
            context.getString(R.string.service_not_logged_in)
        }
        serverVersion?.takeIf { it.first == server }?.let {
            summary += context.getString(R.string.service_server_version, it.second)
        }
        return summary
    }

    /** Renews an access token that ran out, and asks the server for its version. */
    override fun refreshStatus(context: Context, onRefreshed: () -> Unit) {
        val server = serverUrl() ?: return
        val tokenManager = EndurainTokenManager(context.applicationContext)
        if (tokenManager.isLoggedIn() && tokenManager.isAccessTokenExpired()) {
            tokenManager.performTokenRefresh(server) { onRefreshed() }
        }
        Thread {
            serverVersion = try {
                EndurainApiClient(server, tokenManager).fetchVersion()?.let { server to it }
            } catch (e: Exception) {
                LOG.error("Fetching the Endurain server version failed", e)
                null
            }
            onRefreshed()
        }.start()
    }

    override fun showSetup(fragment: Fragment) {
        EndurainSetupBottomSheet().show(fragment.parentFragmentManager, "endurain_setup")
    }

    /**
     * Ends the session on the server and drops the tokens. A session that signed in through an
     * identity provider is ended there too (0.21 on), by opening the provider's logout page.
     */
    override fun logout(context: Context): Boolean {
        val tokenManager = EndurainTokenManager(context)
        val result = serverUrl()?.let { EndurainApiClient(it, tokenManager).logout() }
        tokenManager.clearTokens()
        result?.idpLogoutUrl?.let { openIdpLogout(context, it) }
        return result?.confirmed ?: true
    }

    private fun openIdpLogout(context: Context, url: String) {
        Handler(Looper.getMainLooper()).post {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                LOG.warn("Cannot open the identity provider logout page", e)
            }
        }
    }

    /** The refresh token expires, so it is renewed on a schedule rather than at the next upload. */
    override fun scheduleBackgroundWork(context: Context) {
        ExternalServiceTokenRefreshWorker.schedule(context, this)
    }

    override fun credentialsExpired(context: Context): Boolean =
        EndurainTokenManager(context).isAccessTokenExpired()

    override fun refreshCredentials(context: Context): Boolean {
        val server = serverUrl() ?: return false
        return ExternalServiceCalls.await<Boolean>(WorkoutUploader.DEFAULT_UPLOAD_TIMEOUT_SECONDS) { done ->
            EndurainTokenManager(context).performTokenRefresh(server) { done(it) }
        } == true
    }

    /**
     * Endurain brokers the identity provider itself, so the link comes back naming a session on
     * the server rather than an authorization code, and the setup wizard collects the tokens.
     */
    override fun onLoginCallback(context: Context, uri: Uri) {
        val sessionId = uri.getQueryParameter("session_id")
        // From 0.21 a sign-in that failed comes back with why, such as sso_auto_create_disabled.
        val error = uri.getQueryParameter("error")
        val result = Intent(SSO_CALLBACK_ACTION).apply {
            putExtra("session_id", sessionId)
            putExtra("error", error)
            putExtra("success", sessionId != null)
        }
        if (sessionId == null) {
            LOG.error("SSO callback carried no session id, error: {}", error)
        }
        LocalBroadcastManager.getInstance(context).sendBroadcast(result)
    }

    /**
     * Re-creating an activity to push a changed track destroys one the user may have been looking
     * at, so it is offered as a choice rather than done silently.
     */
    override fun onSettingsScreenCreated(fragment: PreferenceFragmentCompat) {
        val screen = fragment.preferenceScreen
        val replaceOnTrackChange = SwitchPreferenceCompat(screen.context).apply {
            key = GBPrefs.ENDURAIN_REPLACE_ON_TRACK_CHANGE
            setDefaultValue(false)
            layoutResource = R.layout.preference_checkbox
            setIcon(R.drawable.ic_warning)
            setTitle(R.string.pref_endurain_replace_on_track_change_title)
            setSummary(R.string.pref_endurain_replace_on_track_change_summary)
        }
        screen.addPreference(replaceOnTrackChange)
        // Set once it is in the hierarchy: a dependency named on a preference that is not yet
        // attached is resolved against an empty one, and throws.
        replaceOnTrackChange.dependency = autoUploadPrefKey
    }

    override fun activityUrl(context: Context, remoteActivityId: String): String? {
        val server = serverUrl() ?: return null
        // An id from before 0.21 names nothing on the upgraded server: no link until the next sync
        // finds the activity again. Answered from the version already known, without a request.
        if (EndurainApiClient.isOutdatedIdOnKnownServer(server, remoteActivityId) == true) return null
        return "${server.trimEnd('/')}/activity/$remoteActivityId"
    }

    /**
     * Uploads [payload], then sets the activity type, name and header photo on the activity it
     * created. Those last steps are best-effort: they run only after a successful upload and their
     * failure does not change the result, though a name and type that did not land are reported
     * through [WorkoutUploader.UploadResult.metadataApplied] so a re-sync sets them again.
     */
    override fun upload(
        context: Context,
        summary: BaseActivitySummary,
        payload: File
    ): WorkoutUploader.UploadResult {
        val server = serverUrl() ?: return WorkoutUploader.UploadResult(false, null, null)
        val tokenManager = EndurainTokenManager(context)
        val apiClient = EndurainApiClient(server, tokenManager)
        val kind = ActivityKind.fromCode(summary.activityKind)
        val name = WorkoutUploader.nameFor(context, summary)

        return WorkoutUploader.awaitUpload(context) { done ->
            tokenManager.performTokenRefresh(server) {
                LOG.info("Uploading workout '{}' (type {}) to Endurain", name, kind)
                apiClient.uploadActivity(payload) { newId, reason ->
                    if (newId == null) {
                        done(WorkoutUploader.UploadResult(false, null, reason))
                        return@uploadActivity
                    }
                    val metadataApplied = try {
                        apiClient.editActivity(newId, kind, name)
                    } catch (e: Exception) {
                        LOG.warn("Endurain editActivity failed for id {}", newId, e)
                        false
                    }
                    val photoPath = summary.headerPhoto
                    if (photoPath == null) {
                        done(WorkoutUploader.UploadResult(true, newId, null, metadataApplied = metadataApplied))
                        return@uploadActivity
                    }
                    try {
                        apiClient.uploadActivityPhoto(newId, File(photoPath)) { mediaId ->
                            done(WorkoutUploader.UploadResult(true, newId, null, mediaId, metadataApplied))
                        }
                    } catch (e: Exception) {
                        LOG.warn("Endurain uploadActivityPhoto failed for id {}", newId, e)
                        done(WorkoutUploader.UploadResult(true, newId, null, metadataApplied = metadataApplied))
                    }
                }
            }
        }
    }

    override fun updateMetadata(
        context: Context,
        remoteActivityId: String,
        summary: BaseActivitySummary
    ): Boolean {
        val activityId = remoteActivityId.takeIf { it.isNotBlank() } ?: return false
        val server = serverUrl() ?: return false
        val tokenManager = EndurainTokenManager(context)
        val apiClient = EndurainApiClient(server, tokenManager)
        val kind = ActivityKind.fromCode(summary.activityKind)
        val name = WorkoutUploader.nameFor(context, summary)

        return ExternalServiceCalls.await<Boolean>(WorkoutUploader.DEFAULT_UPLOAD_TIMEOUT_SECONDS) { done ->
            tokenManager.performTokenRefresh(server) {
                Thread {
                    done(
                        try {
                            apiClient.editActivity(activityId, kind, name)
                        } catch (e: Exception) {
                            LOG.warn("Endurain editActivity failed for id {}", activityId, e)
                            false
                        }
                    )
                }.start()
            }
        } == true
    }

    /**
     * Endurain can edit an activity's metadata but never its track, so the only way to push a
     * changed track is to delete the activity and upload it again under a new id.
     *
     * That is done unconditionally only when it is purely additive: the activity was uploaded
     * without a track and now has one, which is the case of a workout synced from a watch that
     * records none, with a GPX attached afterwards. Any other change re-creates an activity the
     * user may have been looking at for a while, so it needs their explicit consent.
     */
    override fun updateTrack(
        context: Context,
        remoteActivityId: String,
        payload: File,
        summary: BaseActivitySummary,
        row: WorkoutUpload
    ): TrackUpdateResult {
        val trackAdded = row.hadTrack != true && WorkoutUploader.summaryHasTrack(summary)
        val allowed = trackAdded || GBApplication.getPrefs()
            .getBoolean(GBPrefs.ENDURAIN_REPLACE_ON_TRACK_CHANGE, false)
        if (!allowed) {
            return TrackUpdateResult.Refused(
                context.getString(
                    R.string.workout_upload_status_track_change_declined,
                    context.getString(nameRes)
                )
            )
        }

        val (result, refusal) = recreateActivity(context, summary, remoteActivityId, payload)
        if (result?.remoteActivityId != null) {
            return TrackUpdateResult.Recreated(
                result.remoteActivityId, result.photoMediaId, result.metadataApplied
            )
        }
        return when (refusal) {
            RecreateRefusal.REMOTE_EDITED ->
                TrackUpdateResult.Refused(
                    context.getString(R.string.service_remote_edited, context.getString(nameRes))
                )

            RecreateRefusal.REMOTE_MERGED ->
                TrackUpdateResult.Refused(context.getString(R.string.auto_upload_endurain_remote_merged))

            else -> TrackUpdateResult.Failed
        }
    }

    /** Why a re-create was not carried out, for the message shown to the user. Null means it was. */
    private enum class RecreateRefusal { REMOTE_EDITED, REMOTE_MERGED, FAILED }

    /**
     * Re-creates the activity [remoteActivityId] from [payload], because Endurain has no endpoint
     * that replaces an activity's track: `PUT /api/v1/activities/edit` takes metadata only.
     * Deleting and re-uploading is therefore the only way to push a track, and the reason this
     * operation is destructive at all. An endpoint that replaced a track in place would remove the
     * need for the whole function.
     *
     * Refuses when the remote activity carries anything the user wrote there (a description,
     * private notes or a gear assignment), since re-creating would destroy it, and, from Endurain
     * 0.22, when it also holds data that did not come from this upload: 0.22 adds an upload of an
     * effort the user already has (from Garmin Connect, Strava or another file) to that activity,
     * so deleting it would delete that data too. Whatever the API does let us carry over is read first and restored afterwards, but the activity id changes,
     * so links to it break and anything Endurain later attaches to an activity id would be lost.
     *
     * The re-upload reuses the workout's start time. Endurain wedges a start time that already
     * carries two activities, and every upload at it fails with a 500 from then on, so a workout
     * uploaded by hand more than once cannot be re-created at all:
     * <https://codeberg.org/endurain-project/endurain/issues/858>.
     *
     * Blocking; call off the main thread.
     */
    private fun recreateActivity(
        context: Context,
        summary: BaseActivitySummary,
        remoteActivityId: String,
        payload: File
    ): Pair<WorkoutUploader.UploadResult?, RecreateRefusal?> {
        val activityId = remoteActivityId.takeIf { it.isNotBlank() }
            ?: return null to RecreateRefusal.FAILED
        val server = serverUrl() ?: return null to RecreateRefusal.FAILED
        val apiClient = EndurainApiClient(server, EndurainTokenManager(context))

        val details = when (val lookup = apiClient.getActivityDetails(activityId)) {
            is EndurainActivityLookup.Failed -> return null to RecreateRefusal.FAILED

            // Deleted on the server since we uploaded it. Nothing to preserve and nothing to
            // delete, so this becomes a plain upload that adopts a new id.
            is EndurainActivityLookup.Gone -> null

            is EndurainActivityLookup.Found -> {
                if (lookup.details.holdsOtherData) {
                    LOG.info("Not re-creating Endurain activity {}, it also holds data from elsewhere", activityId)
                    return null to RecreateRefusal.REMOTE_MERGED
                }
                if (lookup.details.hasUserContent) {
                    LOG.info("Not re-creating Endurain activity {}, it carries user edits", activityId)
                    return null to RecreateRefusal.REMOTE_EDITED
                }
                val media = apiClient.listActivityMedia(activityId)
                    ?: return null to RecreateRefusal.FAILED
                if (media.size > 1) {
                    LOG.info("Not re-creating Endurain activity {}, it carries extra media", activityId)
                    return null to RecreateRefusal.REMOTE_EDITED
                }
                // Deleted against the version just read: one edited since is refused (412), not lost.
                if (!apiClient.deleteActivity(activityId, lookup.details)) {
                    return null to RecreateRefusal.FAILED
                }
                lookup.details
            }
        }

        val result = upload(context, summary, payload)
        if (!result.success || result.remoteActivityId == null) {
            // The activity is already gone at this point, so the workout is left with no online
            // copy until the next sync retries it.
            LOG.error("Re-upload of summary {} failed after its activity was deleted", summary.id)
            return null to RecreateRefusal.FAILED
        }
        if (details != null) {
            val restored = apiClient.restoreActivityDetails(
                result.remoteActivityId,
                ActivityKind.fromCode(summary.activityKind),
                WorkoutUploader.nameFor(context, summary),
                details
            )
            return result.copy(metadataApplied = result.metadataApplied && restored) to null
        }
        return result to null
    }

    /**
     * Deletes the media entry a previous sync created ([previousMediaId]) and uploads [photoFile],
     * which is null when the photo was removed locally. Media the user attached on the server is
     * left alone, since only the entry Gadgetbridge created is deleted.
     */
    override fun syncPhoto(
        context: Context,
        remoteActivityId: String,
        photoFile: File?,
        previousMediaId: String?
    ): WorkoutUploader.PhotoSyncResult {
        val failed = WorkoutUploader.PhotoSyncResult(false, previousMediaId)
        val activityId = remoteActivityId.takeIf { it.isNotBlank() }
        if (activityId == null) {
            LOG.warn("Cannot sync photo: empty Endurain activity id")
            return failed
        }
        val server = serverUrl() ?: return failed
        val tokenManager = EndurainTokenManager(context)
        val apiClient = EndurainApiClient(server, tokenManager)

        val result = ExternalServiceCalls.await<WorkoutUploader.PhotoSyncResult>(
            WorkoutUploader.DEFAULT_UPLOAD_TIMEOUT_SECONDS
        ) { done ->
            tokenManager.performTokenRefresh(server) {
                Thread {
                    try {
                        var removed = previousMediaId == null
                        if (previousMediaId != null) {
                            removed = apiClient.deleteActivityMedia(activityId, previousMediaId)
                            if (!removed) {
                                // Already gone server-side counts as removed, so a photo replaced
                                // after a manual deletion still goes through.
                                val remaining = apiClient.listActivityMedia(activityId)
                                removed = remaining != null && remaining.none { it.id == previousMediaId }
                            }
                        }
                        if (photoFile == null) {
                            done(WorkoutUploader.PhotoSyncResult(removed, null))
                        } else {
                            apiClient.uploadActivityPhoto(activityId, photoFile) { mediaId ->
                                done(WorkoutUploader.PhotoSyncResult(mediaId != null, mediaId))
                            }
                        }
                    } catch (e: Exception) {
                        LOG.error("Endurain photo sync failed for activity {}", activityId, e)
                        done(failed)
                    }
                }.start()
            }
        }
        return result ?: failed
    }

    /** Refreshes the access token first, since a lookup with an expired one fails. */
    override fun lookupRemote(context: Context, remoteActivityId: String): RemoteLookup {
        val activityId = remoteActivityId.takeIf { it.isNotBlank() } ?: return RemoteLookup.FAILED
        val server = serverUrl() ?: return RemoteLookup.FAILED
        val tokenManager = EndurainTokenManager(context)
        val apiClient = EndurainApiClient(server, tokenManager)

        return ExternalServiceCalls.await<RemoteLookup>(WorkoutUploader.DEFAULT_UPLOAD_TIMEOUT_SECONDS) { done ->
            tokenManager.performTokenRefresh(server) {
                Thread {
                    done(
                        when (apiClient.getActivityDetails(activityId)) {
                            is EndurainActivityLookup.Found -> RemoteLookup.PRESENT
                            is EndurainActivityLookup.Gone -> RemoteLookup.GONE
                            is EndurainActivityLookup.Failed -> RemoteLookup.FAILED
                        }
                    )
                }.start()
            }
        } ?: RemoteLookup.FAILED
    }

    /**
     * Whether [remoteActivityId] is an integer id recorded against Endurain up to 0.20 while the
     * server is now 0.21 or later. The upgrade converted every id to a UUID and kept no mapping,
     * so the id names nothing there any more; the activity is looked for again by its start (see
     * [relocate]).
     */
    override fun isRemoteIdOutdated(context: Context, remoteActivityId: String): Boolean {
        if (!EndurainApiClient.isLegacyId(remoteActivityId)) return false
        val server = serverUrl() ?: return false
        // Answered from the version already known when there is one: this runs for every workout
        // that is synced, and a token manager is costly to build.
        return EndurainApiClient.isOutdatedIdOnKnownServer(server, remoteActivityId)
            ?: EndurainApiClient(server, EndurainTokenManager(context)).isOutdatedId(remoteActivityId)
    }

    /**
     * Finds the activity [row] recorded for [summary] under an id from before Endurain 0.21, by the
     * workout's start time, since the upgrade kept no mapping from the old ids. The header photo
     * Gadgetbridge attached carries over when it is the activity's only media; with more, which
     * one it was cannot be told, so it is left to the user.
     */
    override fun relocate(context: Context, summary: BaseActivitySummary, row: WorkoutUpload): RemoteRelocation {
        val start = summary.startTime?.time ?: return RemoteRelocation.Gone
        val server = serverUrl() ?: return RemoteRelocation.Failed
        val tokenManager = EndurainTokenManager(context)
        val apiClient = EndurainApiClient(server, tokenManager)

        return ExternalServiceCalls.await<RemoteRelocation>(WorkoutUploader.DEFAULT_UPLOAD_TIMEOUT_SECONDS) { done ->
            tokenManager.performTokenRefresh(server) {
                Thread {
                    done(
                        when (val search = apiClient.findActivityStartingAt(start)) {
                            is EndurainActivitySearch.Found -> RemoteRelocation.Moved(
                                search.activityId,
                                search.mediaIds.singleOrNull()?.takeIf { row.remotePhotoMediaId != null }
                            )

                            EndurainActivitySearch.NotFound -> RemoteRelocation.Gone
                            EndurainActivitySearch.Failed -> RemoteRelocation.Failed
                        }
                    )
                }.start()
            }
        } ?: RemoteRelocation.Failed
    }

    private val LOG = LoggerFactory.getLogger(EndurainService::class.java)

    /** Where the setup wizard listens for the outcome of a browser login. */
    const val SSO_CALLBACK_ACTION = "nodomain.freeyourgadget.gadgetbridge.ENDURAIN_SSO_CALLBACK"
}
