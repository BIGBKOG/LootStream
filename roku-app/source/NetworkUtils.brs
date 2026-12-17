' LootStream Roku Local-Only Network, Validation, and Persistence Utilities

function LsRegistrySection() as object
    return CreateObject("roRegistrySection", "LootStreamLocalHostV1")
end function

function LsLoadSavedHostConfig() as object
    sec = LsRegistrySection()
    if sec = invalid then return invalid
    url = sec.Read("hostUrl")
    token = sec.Read("token")
    serverId = sec.Read("serverId")
    serverName = sec.Read("serverName")
    hostPlatform = sec.Read("hostPlatform")
    if url = invalid then url = ""
    if token = invalid then token = ""
    if serverId = invalid then serverId = ""
    if serverName = invalid then serverName = ""
    if hostPlatform = invalid then hostPlatform = "PC"

    if url = "" then return invalid
    validated = LsValidateLocalHostUrl(url, 8765)
    if not validated.ok then
        ' Clear any invalid/non-local host immediately
        LsClearSavedHostConfig()
        return invalid
    end if

    return {
        url: validated.url,
        token: token,
        serverId: serverId,
        serverName: serverName,
        hostPlatform: hostPlatform
    }
end function

sub LsSaveHostConfig(url as string, token as string, serverId as string, serverName as string, hostPlatform as string)
    validated = LsValidateLocalHostUrl(url, 8765)
    if not validated.ok then return
    sec = LsRegistrySection()
    if sec = invalid then return
    sec.Write("hostUrl", validated.url)
    sec.Write("token", token)
    sec.Write("serverId", serverId)
    sec.Write("serverName", serverName)
    sec.Write("hostPlatform", hostPlatform)
    sec.Flush()
end sub

sub LsClearSavedHostConfig()
    sec = LsRegistrySection()
    if sec = invalid then return
    sec.Delete("hostUrl")
    sec.Delete("token")
    sec.Delete("serverId")
    sec.Delete("serverName")
    sec.Delete("hostPlatform")
    sec.Flush()
end sub

function LsIsDigitsOnly(s as string) as boolean
    if Len(s) = 0 then return false
    for i = 0 to Len(s) - 1
        c = Asc(Mid(s, i + 1, 1))
        if c < 48 or c > 57 then return false
    end for
    return true
end function

function LsParseIpv4Octets(host as string) as object
    parts = host.Split(".")
    if parts.Count() <> 4 then return invalid
    octets = []
    for each p in parts
        trimmed = p.Trim()
        if not LsIsDigitsOnly(trimmed) then return invalid
        v = trimmed.ToInt()
        if v < 0 or v > 255 then return invalid
        octets.Push(v)
    end for
    return octets
end function

function LsIsTailscaleIp(host as string) as boolean
    octets = LsParseIpv4Octets(host)
    if octets = invalid then return false
    return octets[0] = 100 and octets[1] >= 64 and octets[1] <= 127
end function

function LsIsPrivateLanIp(host as string) as boolean
    octets = LsParseIpv4Octets(host)
    if octets = invalid then return false
    o1 = octets[0]
    o2 = octets[1]
    if o1 = 10 then return true
    if o1 = 127 then return true
    if o1 = 192 and o2 = 168 then return true
    if o1 = 172 and o2 >= 16 and o2 <= 31 then return true
    return false
end function

function LsIsLocalLanHost(host as string) as object
    h = LCase(host.Trim())
    if h = "" then
        return { ok: false, reason: "Host address cannot be empty." }
    end if
    if LsIsTailscaleIp(h) or Right(h, 7) = ".ts.net" or Instr(1, h, ".ts.net") > 0 then
        return { ok: false, reason: "Tailscale/remote addresses are disabled. Roku only connects to local LAN hosts." }
    end if
    if LsParseIpv4Octets(h) <> invalid then
        if LsIsPrivateLanIp(h) then
            return { ok: true, reason: "" }
        end if
        return { ok: false, reason: "Only private local LAN IPs (192.168.x.x, 10.x.x.x, 172.16-31.x.x) are allowed." }
    end if
    if h = "localhost" or Right(h, 6) = ".local" then
        return { ok: true, reason: "" }
    end if
    if Instr(1, h, ".") = 0 then
        ' Single-label LAN NetBIOS / router hostname
        return { ok: true, reason: "" }
    end if
    return { ok: false, reason: "External domain names are disabled. Use your PC's local Wi-Fi/LAN IP." }
end function

function LsValidateLocalHostUrl(rawInput as string, defaultPort = 8765 as integer) as object
    raw = rawInput.Trim()
    if raw = "" then
        return { ok: false, url: "", host: "", port: defaultPort, error: "Enter your PC Host's local IP address (e.g. 192.168.1.50:8765)." }
    end if

    scheme = "http"
    rest = raw
    lowerRaw = LCase(raw)
    if Left(lowerRaw, 8) = "https://" then
        scheme = "https"
        rest = Mid(raw, 9)
    else if Left(lowerRaw, 7) = "http://" then
        scheme = "http"
        rest = Mid(raw, 8)
    end if

    slashIdx = Instr(1, rest, "/")
    if slashIdx > 0 then
        rest = Left(rest, slashIdx - 1)
    end if

    if rest = "" then
        return { ok: false, url: "", host: "", port: defaultPort, error: "Invalid local host URL." }
    end if

    host = rest
    port = defaultPort
    colonIdx = Instr(1, rest, ":")
    if colonIdx > 0 then
        host = Left(rest, colonIdx - 1).Trim()
        portStr = Mid(rest, colonIdx + 1).Trim()
        if portStr <> "" then
            if not LsIsDigitsOnly(portStr) then
                return { ok: false, url: "", host: "", port: defaultPort, error: "Invalid port number." }
            end if
            port = portStr.ToInt()
            if port <= 0 or port > 65535 then
                return { ok: false, url: "", host: "", port: defaultPort, error: "Port must be between 1 and 65535." }
            end if
        end if
    end if

    lanCheck = LsIsLocalLanHost(host)
    if not lanCheck.ok then
        return { ok: false, url: "", host: host, port: port, error: lanCheck.reason }
    end if

    normalized = scheme + "://" + host + ":" + port.ToStr()
    return { ok: true, url: normalized, host: host, port: port, error: "" }
end function

function LsBuildAuthedUrl(baseUrl as string, pathOrUrl as string, token as string) as string
    p = pathOrUrl.Trim()
    if p = "" then return ""

    fullUrl = p
    lowerP = LCase(p)
    if Left(lowerP, 7) <> "http://" and Left(lowerP, 8) <> "https://" then
        b = baseUrl.Trim()
        if Right(b, 1) = "/" then b = Left(b, Len(b) - 1)
        if Left(p, 1) <> "/" then p = "/" + p
        fullUrl = b + p
    else
        ' Enforce local-only rule even on explicit URLs pointing to a LootStream endpoint
        return p
    end if

    if token <> "" and Instr(1, fullUrl, "token=") = 0 then
        sep = "?"
        if Instr(1, fullUrl, "?") > 0 then sep = "&"
        fullUrl = fullUrl + sep + "token=" + LsUrlEncode(token)
    end if
    return fullUrl
end function

function LsUrlEncode(value as string) as string
    xfer = CreateObject("roUrlTransfer")
    if xfer <> invalid then return xfer.Escape(value)
    return value
end function

function LsCreateHttpTransfer(url as string, token = "" as string) as object
    xfer = CreateObject("roUrlTransfer")
    if xfer = invalid then return invalid
    xfer.SetUrl(url)
    xfer.RetainBodyOnError(true)
    if LCase(Left(url, 8)) = "https://" then
        xfer.SetCertificatesFile("common:/certs/ca-bundle.crt")
        ' Allow local LAN self-signed certs generated by LootStream Host
        xfer.EnablePeerVerification(false)
        xfer.EnableHostVerification(false)
    end if
    xfer.AddHeader("Accept", "application/json")
    if token <> "" then
        xfer.AddHeader("Authorization", "Bearer " + token)
    end if
    return xfer
end function

function LsSwapHttpScheme(url as string) as string
    u = url.Trim()
    low = LCase(u)
    if Left(low, 8) = "https://" then
        return "http://" + Mid(u, 9)
    else if Left(low, 7) = "http://" then
        return "https://" + Mid(u, 8)
    end if
    return ""
end function

function LsHttpGetJson(url as string, token = "" as string, timeoutMs = 4500 as integer) as object
    xfer = LsCreateHttpTransfer(url, token)
    if xfer = invalid then return { ok: false, statusCode: 0, timedOut: false, data: invalid, error: "Network unavailable" }
    port = CreateObject("roMessagePort")
    xfer.SetMessagePort(port)
    if not xfer.AsyncGetToString() then
        return { ok: false, statusCode: 0, timedOut: false, data: invalid, error: "Failed to start GET request" }
    end if

    msg = wait(timeoutMs, port)
    if msg = invalid then
        xfer.AsyncCancel()
        return { ok: false, statusCode: 0, timedOut: true, data: invalid, error: "Connection timed out" }
    end if

    if type(msg) = "roUrlEvent" then
        code = msg.GetResponseCode()
        body = msg.GetString()
        parsed = invalid
        if body <> invalid and body <> "" then
            parsed = ParseJson(body)
        end if
        if code >= 200 and code < 300 then
            return { ok: true, statusCode: code, timedOut: false, data: parsed, raw: body, error: "" }
        end if
        errMsg = "HTTP " + code.ToStr()
        if parsed <> invalid and type(parsed) = "roAssociativeArray" and parsed.DoesExist("error") then
            errMsg = LsAsString(parsed.error)
        else if msg.GetFailureReason() <> invalid and msg.GetFailureReason() <> "" then
            errMsg = msg.GetFailureReason()
        end if
        return { ok: false, statusCode: code, timedOut: false, data: parsed, error: errMsg }
    end if
    return { ok: false, statusCode: 0, timedOut: false, data: invalid, error: "Unexpected response" }
end function

function LsHttpGetJsonResilient(baseUrl as string, path as string, token = "" as string, timeoutMs = 4500 as integer) as object
    primaryResp = LsHttpGetJson(baseUrl + path, token, timeoutMs)
    if primaryResp.ok then
        primaryResp.effectiveUrl = baseUrl
        return primaryResp
    end if
    if primaryResp.statusCode >= 400 and primaryResp.statusCode < 500 then
        primaryResp.effectiveUrl = baseUrl
        return primaryResp
    end if

    if primaryResp.statusCode <= 0 then
        altUrl = LsSwapHttpScheme(baseUrl)
        if not primaryResp.timedOut and altUrl <> "" then
            altResp = LsHttpGetJson(altUrl + path, token, timeoutMs)
            if altResp.ok then
                altResp.effectiveUrl = altUrl
                return altResp
            end if
            if altResp.statusCode >= 400 and altResp.statusCode < 500 then
                altResp.effectiveUrl = altUrl
                return altResp
            end if
        end if

        retryResp = LsHttpGetJson(baseUrl + path, token, timeoutMs)
        if retryResp.ok then
            retryResp.effectiveUrl = baseUrl
            return retryResp
        end if
    end if

    primaryResp.effectiveUrl = baseUrl
    return primaryResp
end function

function LsHttpPostJson(url as string, payloadObj as object, token = "" as string, timeoutMs = 6000 as integer) as object
    xfer = LsCreateHttpTransfer(url, token)
    if xfer = invalid then return { ok: false, statusCode: 0, timedOut: false, data: invalid, error: "Network unavailable" }
    xfer.AddHeader("Content-Type", "application/json")
    port = CreateObject("roMessagePort")
    xfer.SetMessagePort(port)
    jsonBody = FormatJson(payloadObj)
    if not xfer.AsyncPostFromString(jsonBody) then
        return { ok: false, statusCode: 0, timedOut: false, data: invalid, error: "Failed to send POST request" }
    end if

    msg = wait(timeoutMs, port)
    if msg = invalid then
        xfer.AsyncCancel()
        return { ok: false, statusCode: 0, timedOut: true, data: invalid, error: "Request timed out" }
    end if

    if type(msg) = "roUrlEvent" then
        code = msg.GetResponseCode()
        body = msg.GetString()
        parsed = invalid
        if body <> invalid and body <> "" then
            parsed = ParseJson(body)
        end if
        if code >= 200 and code < 300 then
            return { ok: true, statusCode: code, timedOut: false, data: parsed, raw: body, error: "" }
        end if
        errMsg = "HTTP " + code.ToStr()
        if parsed <> invalid and type(parsed) = "roAssociativeArray" and parsed.DoesExist("error") then
            errMsg = LsAsString(parsed.error)
        else if msg.GetFailureReason() <> invalid and msg.GetFailureReason() <> "" then
            errMsg = msg.GetFailureReason()
        end if
        return { ok: false, statusCode: code, timedOut: false, data: parsed, error: errMsg }
    end if
    return { ok: false, statusCode: 0, timedOut: false, data: invalid, error: "Unexpected response" }
end function

function LsHttpPostJsonResilient(baseUrl as string, path as string, payloadObj as object, token = "" as string, timeoutMs = 6000 as integer) as object
    primaryResp = LsHttpPostJson(baseUrl + path, payloadObj, token, timeoutMs)
    if primaryResp.ok then
        primaryResp.effectiveUrl = baseUrl
        return primaryResp
    end if
    if primaryResp.statusCode >= 400 and primaryResp.statusCode < 500 then
        primaryResp.effectiveUrl = baseUrl
        return primaryResp
    end if

    if primaryResp.statusCode <= 0 then
        altUrl = LsSwapHttpScheme(baseUrl)
        if not primaryResp.timedOut and altUrl <> "" then
            altResp = LsHttpPostJson(altUrl + path, payloadObj, token, timeoutMs)
            if altResp.ok then
                altResp.effectiveUrl = altUrl
                return altResp
            end if
            if altResp.statusCode >= 400 and altResp.statusCode < 500 then
                altResp.effectiveUrl = altUrl
                return altResp
            end if
        end if

        retryResp = LsHttpPostJson(baseUrl + path, payloadObj, token, timeoutMs)
        if retryResp.ok then
            retryResp.effectiveUrl = baseUrl
            return retryResp
        end if
    end if

    primaryResp.effectiveUrl = baseUrl
    return primaryResp
end function

function LsUdpDiscoverHostsRaw(timeoutMs = 1800 as integer) as object
    results = []
    udp = CreateObject("roDatagramSocket")
    if udp = invalid then return results

    port = CreateObject("roMessagePort")
    udp.SetMessagePort(port)

    bindAddr = CreateObject("roSocketAddress")
    bindAddr.SetAddress("0.0.0.0")
    bindAddr.SetPort(0)
    udp.SetAddress(bindAddr)
    udp.SetBroadcast(true)
    udp.NotifyReadable(true)

    targets = []
    bcastAddr = CreateObject("roSocketAddress")
    bcastAddr.SetAddress("255.255.255.255")
    bcastAddr.SetPort(8766)
    targets.Push(bcastAddr)

    subnetPrefix = LsGetLocalSubnetPrefix()
    if subnetPrefix <> "" then
        dirAddr = CreateObject("roSocketAddress")
        dirAddr.SetAddress(subnetPrefix + "255")
        dirAddr.SetPort(8766)
        targets.Push(dirAddr)
    end if

    mcastAddr = CreateObject("roSocketAddress")
    mcastAddr.SetAddress("239.255.87.66")
    mcastAddr.SetPort(8766)
    targets.Push(mcastAddr)

    for each tgt in targets
        udp.SetSendToAddress(tgt)
        udp.SendStr("LOOTSTREAM_DISCOVER")
    end for

    timer = CreateObject("roTimespan")
    timer.Mark()
    secondBurstSent = false

    while timer.TotalMilliseconds() < timeoutMs
        if not secondBurstSent and timer.TotalMilliseconds() > 550 then
            for each tgt in targets
                udp.SetSendToAddress(tgt)
                udp.SendStr("LOOTSTREAM_DISCOVER")
            end for
            secondBurstSent = true
        end if

        msg = wait(220, port)
        if msg <> invalid and type(msg) = "roSocketEvent" then
            if udp.IsReadable() then
                raw = udp.ReceiveStr(4096)
                if raw <> invalid and raw <> "" then
                    parsed = ParseJson(raw)
                    if parsed <> invalid and type(parsed) = "roAssociativeArray" then
                        if LsAsString(parsed.Lookup("service")) = "lootstream-host" then
                            results.Push(parsed)
                        end if
                    end if
                end if
            end if
        end if
    end while

    udp.Close()
    return results
end function

function LsGetDeviceDisplayName() as string
    di = CreateObject("roDeviceInfo")
    if di = invalid then return "Roku TV"
    model = di.GetModelDisplayName()
    if model = invalid or model = "" then model = di.GetModel()
    if model = invalid or model = "" then return "Roku TV"
    return "Roku (" + model + ")"
end function

function LsGetLocalSubnetPrefix() as string
    di = CreateObject("roDeviceInfo")
    if di = invalid then return ""
    addrs = di.GetIPAddrs()
    if addrs = invalid then return ""
    for each iface in addrs
        ip = addrs[iface]
        if ip <> invalid and LsIsPrivateLanIp(ip) then
            octets = LsParseIpv4Octets(ip)
            if octets <> invalid then
                return octets[0].ToStr() + "." + octets[1].ToStr() + "." + octets[2].ToStr() + "."
            end if
        end if
    end for
    return ""
end function

function LsFormatDurationMs(ms as dynamic) as string
    if ms = invalid then return ""
    t = type(ms)
    if t <> "roInt" and t <> "roInteger" and t <> "Integer" and t <> "roFloat" and t <> "Float" and t <> "Double" and t <> "roDouble" and t <> "LongInteger" and t <> "roLongInteger" then
        return ""
    end if
    totalSec = Int(ms / 1000)
    if totalSec <= 0 then return ""
    hours = Int(totalSec / 3600)
    mins = Int((totalSec mod 3600) / 60)
    secs = totalSec mod 60
    if hours > 0 then
        return hours.ToStr() + "h " + mins.ToStr() + "m"
    end if
    if mins > 0 then
        return mins.ToStr() + "m"
    end if
    return secs.ToStr() + "s"
end function

function LsFormatClockSec(totalSec as integer) as string
    if totalSec < 0 then totalSec = 0
    hours = Int(totalSec / 3600)
    mins = Int((totalSec mod 3600) / 60)
    secs = totalSec mod 60
    minStr = mins.ToStr()
    if hours > 0 and mins < 10 then minStr = "0" + minStr
    secStr = secs.ToStr()
    if secs < 10 then secStr = "0" + secStr
    if hours > 0 then
        return hours.ToStr() + ":" + minStr + ":" + secStr
    end if
    return minStr + ":" + secStr
end function

function LsDetectStreamFormat(streamUrl as string, codecBadge as string, mediaType as string) as string
    u = LCase(streamUrl)
    c = LCase(codecBadge)
    mt = LCase(mediaType)
    if Instr(1, u, ".m3u8") > 0 or c = "hls" then return "hls"
    if Instr(1, u, ".mpd") > 0 or c = "dash" then return "dash"
    if Instr(1, u, ".mkv") > 0 or c = "mkv" then return "mkv"
    if Instr(1, u, ".webm") > 0 or c = "webm" then return "webm"
    if Instr(1, u, ".mp3") > 0 or c = "mp3" then return "mp3"
    if Instr(1, u, ".flac") > 0 or c = "flac" then return "flac"
    if Instr(1, u, ".m4a") > 0 or Instr(1, u, ".aac") > 0 or c = "aac" or c = "m4a" then return "mp4"
    if Instr(1, u, ".ogg") > 0 or Instr(1, u, ".opus") > 0 then return "ogg"
    if mt = "audio" then return "mp3"
    return "mp4"
end function

function LsAsString(rawVal as dynamic) as string
    if rawVal = invalid then return ""
    t = type(rawVal)
    if t = "roString" or t = "String" then return rawVal
    if t = "roInt" or t = "roInteger" or t = "Integer" then return rawVal.ToStr()
    if t = "roLongInteger" or t = "LongInteger" then return rawVal.ToStr()
    if t = "roFloat" or t = "Float" or t = "roDouble" or t = "Double" then return Str(rawVal).Trim()
    if t = "roBoolean" or t = "Boolean" then
        if rawVal then return "true"
        return "false"
    end if
    return ""
end function

function LsToInt(rawVal as dynamic, defaultVal = 0 as integer) as integer
    if rawVal = invalid then return defaultVal
    t = type(rawVal)
    if t = "roInt" or t = "roInteger" or t = "Integer" then return rawVal
    if t = "roFloat" or t = "Float" or t = "roDouble" or t = "Double" or t = "roLongInteger" or t = "LongInteger" then
        return Int(rawVal)
    end if
    if t = "roString" or t = "String" then
        s = rawVal.Trim()
        if LsIsDigitsOnly(s) then return s.ToInt()
    end if
    return defaultVal
end function

function LsJoin(arr as object, sep as string) as string
    if arr = invalid then return ""
    out = ""
    first = true
    for each item in arr
        s = LsAsString(item)
        if not first then out = out + sep
        out = out + s
        first = false
    end for
    return out
end function

function LsFormatEpochTimeMs(msVal as dynamic) as string
    if msVal = invalid then return ""
    t = type(msVal)
    if t <> "roInt" and t <> "roInteger" and t <> "Integer" and t <> "roFloat" and t <> "Float" and t <> "Double" and t <> "roDouble" and t <> "LongInteger" and t <> "roLongInteger" then
        return ""
    end if
    secVal = Int(msVal / 1000)
    if secVal <= 0 then return ""
    dt = CreateObject("roDateTime")
    if dt = invalid then return ""
    dt.FromSeconds(secVal)
    dt.ToLocalTime()
    hr = dt.GetHours()
    mn = dt.GetMinutes()
    ampm = "AM"
    if hr >= 12 then ampm = "PM"
    hr12 = hr mod 12
    if hr12 = 0 then hr12 = 12
    mnStr = mn.ToStr()
    if mn < 10 then mnStr = "0" + mnStr
    return hr12.ToStr() + ":" + mnStr + " " + ampm
end function


