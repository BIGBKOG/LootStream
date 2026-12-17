sub Init()
    m.top.functionName = "RunSync"
end sub

sub RunSync()
    validated = LsValidateLocalHostUrl(m.top.hostUrl, 8765)
    if not validated.ok then
        m.top.result = { ok: false, error: validated.error }
        return
    end if
    itemId = m.top.itemId
    if itemId = invalid or itemId = "" then
        m.top.result = { ok: false, error: "Missing item ID." }
        return
    end if

    action = LCase(m.top.action)
    endpoint = validated.url + "/api/items/" + LsUrlEncode(itemId) + "/" + action
    payload = {}

    if action = "iptv_favorite" then
        endpoint = validated.url + "/api/dvr/iptv/channel/favorite"
        payload = {
            channelId: itemId,
            isFavorite: m.top.isFavorite
        }
    else if action = "progress" then
        payload = {
            positionMs: m.top.positionMs,
            durationMs: m.top.durationMs,
            watchStatus: m.top.watchStatus
        }
        if m.top.watchedDeltaMs > 0 then
            payload.watchedDeltaMs = m.top.watchedDeltaMs
            payload.profileId = m.top.profileId
            payload.profileName = m.top.profileName
            payload.title = m.top.title
            payload.mediaType = m.top.mediaType
        end if
    else if action = "favorite" then
        payload = { isFavorite: m.top.isFavorite }
    else if action = "watched" then
        payload = { watchStatus: m.top.watchStatus }
    end if

    resp = LsHttpPostJson(endpoint, payload, m.top.token, 5000)
    m.top.result = {
        ok: resp.ok,
        action: action,
        itemId: itemId,
        error: resp.error
    }
end sub
