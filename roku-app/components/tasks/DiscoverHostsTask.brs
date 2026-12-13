sub Init()
    m.top.functionName = "RunDiscovery"
end sub

sub RunDiscovery()
    hostsById = {}
    orderedHosts = []
    subnetPrefix = LsGetLocalSubnetPrefix()

    ' 1. Probe saved local host URL first (with HTTP/HTTPS fallback & retry)
    savedUrl = ""
    if m.top.savedHostUrl <> invalid then savedUrl = m.top.savedHostUrl.Trim()
    if savedUrl <> "" then
        vSaved = LsValidateLocalHostUrl(savedUrl, 8765)
        if vSaved.ok then
            probed = ProbeHostInfo(vSaved.url, "", "Saved Local Host", "PC")
            if probed <> invalid then
                key = GetHostDedupKey(probed)
                hostsById[key] = probed
                orderedHosts.Push(probed)
            end if
        end if
    end if

    ' 2. UDP LAN Broadcast + Directed Subnet Broadcast + Multicast Discovery (:8766)
    udpPayloads = LsUdpDiscoverHostsRaw(2000)
    for each parsed in udpPayloads
        ProcessDiscoveredPayload(parsed, subnetPrefix, hostsById, orderedHosts)
    end for

    ' 3. Fast batched /24 HTTP+HTTPS fallback scan if UDP broadcast/multicast is filtered
    if orderedHosts.Count() = 0 and subnetPrefix <> "" then
        RunBatchedSubnetScan(subnetPrefix, hostsById, orderedHosts)
    end if

    m.top.result = {
        ok: true,
        hosts: orderedHosts,
        subnetPrefix: subnetPrefix
    }
end sub

sub RunBatchedSubnetScan(subnetPrefix as string, hostsById as object, orderedHosts as object)
    batchSize = 24
    tlsCandidates = []
    idx = 1

    while idx <= 254
        port = CreateObject("roMessagePort")
        transfersById = {}
        urlById = {}
        activeCount = 0

        batchEnd = idx + batchSize - 1
        if batchEnd > 254 then batchEnd = 254

        for oct = idx to batchEnd
            candidateUrl = "http://" + subnetPrefix + oct.ToStr() + ":8765"
            xfer = LsCreateHttpTransfer(candidateUrl + "/api/info", "")
            if xfer <> invalid then
                xfer.SetMessagePort(port)
                if xfer.AsyncGetToString() then
                    sid = xfer.GetIdentity().ToStr()
                    transfersById[sid] = xfer
                    urlById[sid] = candidateUrl
                    activeCount = activeCount + 1
                end if
            end if
        end for

        batchTimer = CreateObject("roTimespan")
        batchTimer.Mark()
        while activeCount > 0 and batchTimer.TotalMilliseconds() < 420
            msg = wait(120, port)
            if msg <> invalid and type(msg) = "roUrlEvent" then
                sid = msg.GetSourceIdentity().ToStr()
                if transfersById.DoesExist(sid) then
                    transfersById.Delete(sid)
                    activeCount = activeCount - 1
                end if
                baseUrl = urlById.Lookup(sid)
                if baseUrl = invalid then baseUrl = ""
                code = msg.GetResponseCode()
                if code >= 200 and code < 300 and baseUrl <> "" then
                    parsed = ParseJson(msg.GetString())
                    if parsed <> invalid and type(parsed) = "roAssociativeArray" then
                        probed = BuildHostObjFromInfo(baseUrl, parsed, "", "LootStream PC", "PC")
                        if probed <> invalid then
                            key = GetHostDedupKey(probed)
                            if not hostsById.DoesExist(key) then
                                hostsById[key] = probed
                                orderedHosts.Push(probed)
                            end if
                        end if
                    end if
                else if code <= 0 and baseUrl <> "" and batchTimer.TotalMilliseconds() < 260 then
                    ' Fast non-timeout failure may indicate HTTPS TLS active on port 8765
                    httpsCandidate = LsSwapHttpScheme(baseUrl)
                    if httpsCandidate <> "" then tlsCandidates.Push(httpsCandidate)
                end if
            end if
        end while

        for each remId in transfersById
            transfersById[remId].AsyncCancel()
        end for

        if orderedHosts.Count() > 0 then exit while
        idx = batchEnd + 1
    end while

    if orderedHosts.Count() = 0 and tlsCandidates.Count() > 0 then
        for each httpsUrl in tlsCandidates
            probedTls = ProbeHostInfo(httpsUrl, "", "LootStream PC", "PC")
            if probedTls <> invalid then
                key = GetHostDedupKey(probedTls)
                if not hostsById.DoesExist(key) then
                    hostsById[key] = probedTls
                    orderedHosts.Push(probedTls)
                end if
            end if
        end for
    end if
end sub

sub ProcessDiscoveredPayload(payload as object, subnetPrefix as string, hostsById as object, orderedHosts as object)
    urls = payload.Lookup("urls")
    if urls = invalid or type(urls) <> "roArray" then return

    serverId = LsAsString(payload.Lookup("serverId"))
    serverName = LsAsString(payload.Lookup("serverName"))
    if serverName = "" then serverName = "LootStream PC"
    platform = LsAsString(payload.Lookup("hostPlatform"))
    if platform = "" then platform = "PC"

    prioritized = []
    secondary = []
    for each rawUrl in urls
        v = LsValidateLocalHostUrl(LsAsString(rawUrl), 8765)
        if v.ok then
            if subnetPrefix <> "" and Instr(1, v.url, subnetPrefix) > 0 then
                prioritized.Push(v.url)
            else
                secondary.Push(v.url)
            end if
        end if
    end for
    for each su in secondary
        prioritized.Push(su)
    end for

    for each candUrl in prioritized
        probed = ProbeHostInfo(candUrl, serverId, serverName, platform)
        if probed <> invalid then
            key = GetHostDedupKey(probed)
            if not hostsById.DoesExist(key) then
                hostsById[key] = probed
                orderedHosts.Push(probed)
            end if
            exit for
        end if
    end for
end sub

function BuildHostObjFromInfo(localUrl as string, d as object, fallbackId as string, fallbackName as string, fallbackPlatform as string) as object
    if d = invalid then return invalid
    sId = LsAsString(d.Lookup("serverId"))
    if sId = "" then sId = fallbackId
    sName = LsAsString(d.Lookup("serverName"))
    if sName = "" then sName = fallbackName
    if sId = "" and sName = "" then return invalid

    plat = LsAsString(d.Lookup("hostPlatform"))
    if plat = "" then plat = fallbackPlatform

    reqPin = (d.Lookup("requiresPin") = true)
    itemCount = LsToInt(d.Lookup("itemCount"), 0)
    ver = LsAsString(d.Lookup("version"))

    return {
        url: localUrl,
        serverId: sId,
        serverName: sName,
        hostPlatform: plat,
        requiresPin: reqPin,
        itemCount: itemCount,
        version: ver
    }
end function

function ProbeHostInfo(localUrl as string, fallbackId as string, fallbackName as string, fallbackPlatform as string) as object
    resp = LsHttpGetJsonResilient(localUrl, "/api/info", "", 1500)
    if not resp.ok or resp.data = invalid or type(resp.data) <> "roAssociativeArray" then
        return invalid
    end if
    effectiveUrl = LsAsString(resp.Lookup("effectiveUrl"))
    if effectiveUrl = "" then effectiveUrl = localUrl
    return BuildHostObjFromInfo(effectiveUrl, resp.data, fallbackId, fallbackName, fallbackPlatform)
end function

function GetHostDedupKey(hostObj as object) as string
    if hostObj.serverId <> invalid and hostObj.serverId <> "" then return hostObj.serverId
    return hostObj.url
end function
