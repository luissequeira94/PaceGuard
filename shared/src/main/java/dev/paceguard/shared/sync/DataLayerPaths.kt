package dev.paceguard.shared.sync

object DataLayerPaths {
    const val PATH_ATHLETE_PROFILE = "/paceguard/athlete_profile"
    const val PATH_WORKOUTS = "/paceguard/workouts"
    const val PATH_SYNC_ACK = "/paceguard/sync_ack"
    const val PATH_PING = "/paceguard/ping"
    const val PATH_PONG = "/paceguard/pong"
    const val PATH_SESSION_UPLOAD_PREFIX = "/paceguard/session_upload/"
    const val PATH_SESSION_ACK_PREFIX = "/paceguard/session_ack/"
    const val PATH_RUN_LOG_UPLOAD_PREFIX = "/paceguard/run_log_upload/"
    const val PATH_RUN_LOG_ACK_PREFIX = "/paceguard/run_log_ack/"
    const val PATH_REQUEST_LOG_SYNC = "/paceguard/request_log_sync"

    const val KEY_PAYLOAD_JSON = "payload_json"
    const val KEY_UPDATED_AT = "updated_at"
    const val KEY_SESSION_ASSET = "session_asset"
    const val KEY_SESSION_ID = "session_id"
    const val KEY_LOG_ASSET = "log_asset"
    const val KEY_LOG_ID = "log_id"
    const val KEY_LOG_META_JSON = "log_meta_json"
}

object DeterministicIdGenerator {
    fun sessionRecordId(sessionId: String): String = "paceguard:session:$sessionId"
    fun hrRecordId(sessionId: String): String = "paceguard:hr:$sessionId"
    fun speedRecordId(sessionId: String): String = "paceguard:speed:$sessionId"
    fun distanceRecordId(sessionId: String): String = "paceguard:dist:$sessionId"
    fun cadenceRecordId(sessionId: String): String = "paceguard:cadence:$sessionId"
}
