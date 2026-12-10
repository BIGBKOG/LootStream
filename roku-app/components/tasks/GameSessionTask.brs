sub Init()
    m.top.functionName = "ExecuteGameSessionTask"
end sub

sub ExecuteGameSessionTask()
    rawUrl = ""
    if m.top.hostUrl <> invalid then rawUrl = m.top.hostUrl.Trim()
    token = ""
    if m.top.token <> invalid then token = m.top.token.Trim()
    act = "start"
    if m.top.action <> invalid then act = LCase(m.top.action.Trim())
    itemId = ""
    if m.top.itemId <> invalid then itemId = m.top.itemId.Trim()
    sid = ""
    if m.top.sessionId <> invalid then sid = m.top.sessionId.Trim()

    validated = LsValidateLocalHostUrl(rawUrl, 8765)
    if not validated.ok then
        m.top.result = { ok: false, action: act, error: validated.error }
        return
    end if
    baseUrl = validated.url

    if act = "start" then
        resp = LsHttpPostJson(baseUrl + "/api/games/" + LsUrlEncode(itemId) + "/session/start", {}, token, 9000)
        if resp.ok and resp.data <> invalid and type(resp.data) = "roAssociativeArray" then
            outData = resp.data
            outData["action"] = "start"
            m.top.result = outData
        else
            m.top.result = { ok: false, action: "start", error: resp.error }
        end if
    else if act = "poll" then
        resp = LsHttpGetJson(baseUrl + "/api/games/session/" + LsUrlEncode(sid) + "/status", token, 4500)
        if resp.ok and resp.data <> invalid and type(resp.data) = "roAssociativeArray" then
            outData = resp.data
            outData["action"] = "poll"
            m.top.result = outData
        else
            m.top.result = { ok: false, action: "poll", error: resp.error }
        end if
    else if act = "save" then
        resp = LsHttpPostJson(baseUrl + "/api/games/session/" + LsUrlEncode(sid) + "/save", {}, token, 6000)
        if resp.ok and resp.data <> invalid and type(resp.data) = "roAssociativeArray" then
            outData = resp.data
            outData["action"] = "save"
            m.top.result = outData
        else
            m.top.result = { ok: false, action: "save", error: resp.error }
        end if
    else if act = "stop" then
        resp = LsHttpPostJson(baseUrl + "/api/games/session/" + LsUrlEncode(sid) + "/stop", {}, token, 5000)
        m.top.result = { ok: resp.ok, action: "stop" }
    else
        m.top.result = { ok: false, action: act, error: "Unsupported game action" }
    end if
end sub
