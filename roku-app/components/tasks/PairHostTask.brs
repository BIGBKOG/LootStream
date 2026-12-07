sub Init()
    m.top.functionName = "RunPair"
end sub

sub RunPair()
    rawUrl = ""
    if m.top.hostUrl <> invalid then rawUrl = m.top.hostUrl.Trim()

    validated = LsValidateLocalHostUrl(rawUrl, 8765)
    if not validated.ok then
        m.top.result = {
            ok: false,
            error: validated.error
        }
        return
    end if

    localUrl = validated.url

    ' Verify reachability and fetch host info on local LAN
    infoResp = LsHttpGetJson(localUrl + "/api/info", "", 3500)
    if not infoResp.ok or infoResp.data = invalid or type(infoResp.data) <> "roAssociativeArray" then
        errText = "Could not reach LootStream Host at " + localUrl + ". Ensure your PC host is running on the same Wi-Fi/LAN."
        if infoResp.error <> invalid and infoResp.error <> "" then
            errText = errText + " (" + infoResp.error + ")"
        end if
        m.top.result = {
            ok: false,
            error: errText
        }
        return
    end if

    infoData = infoResp.data
    reqPin = (infoData.Lookup("requiresPin") = true)
    sName = LsAsString(infoData.Lookup("serverName"))
    if sName = "" then sName = "LootStream PC"
    sId = LsAsString(infoData.Lookup("serverId"))
    plat = LsAsString(infoData.Lookup("hostPlatform"))
    if plat = "" then plat = "PC"
    itemCnt = LsToInt(infoData.Lookup("itemCount"), 0)

    if m.top.probeOnly = true then
        m.top.result = {
            ok: true,
            probeOnly: true,
            host: {
                url: localUrl,
                serverId: sId,
                serverName: sName,
                hostPlatform: plat,
                requiresPin: reqPin,
                itemCount: itemCnt
            }
        }
        return
    end if

    quickCode = ""
    if m.top.quickCode <> invalid then quickCode = m.top.quickCode.Trim()
    pin = ""
    if m.top.pin <> invalid then pin = m.top.pin.Trim()

    payload = {
        deviceName: LsGetDeviceDisplayName()
    }
    if quickCode <> "" then
        payload.quickCode = quickCode
    else if pin <> "" then
        payload.pin = pin
    end if

    pairResp = LsHttpPostJson(localUrl + "/api/pair", payload, "", 5500)
    if not pairResp.ok or pairResp.data = invalid or type(pairResp.data) <> "roAssociativeArray" then
        errMsg = "Pairing failed."
        if pairResp.error <> invalid and pairResp.error <> "" then errMsg = pairResp.error
        m.top.result = {
            ok: false,
            statusCode: pairResp.statusCode,
            error: errMsg
        }
        return
    end if

    pdata = pairResp.data
    token = LsAsString(pdata.Lookup("token"))
    pSid = LsAsString(pdata.Lookup("serverId"))
    if pSid <> "" then sId = pSid
    pSname = LsAsString(pdata.Lookup("serverName"))
    if pSname <> "" then sName = pSname
    pPlat = LsAsString(pdata.Lookup("hostPlatform"))
    if pPlat <> "" then plat = pPlat

    if token = "" then
        m.top.result = {
            ok: false,
            error: "Host did not return an authentication token."
        }
        return
    end if

    ' Intentionally ignore any tailscaleIp/remoteUrl returned by host: Roku is strictly local LAN only.
    LsSaveHostConfig(localUrl, token, sId, sName, plat)

    m.top.result = {
        ok: true,
        probeOnly: false,
        hostUrl: localUrl,
        token: token,
        serverId: sId,
        serverName: sName,
        hostPlatform: plat
    }
end sub
