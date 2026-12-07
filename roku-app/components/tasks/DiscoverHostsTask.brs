sub Init()
    m.top.functionName = "RunDiscovery"
end sub

sub RunDiscovery()
    hostsById = {}
    orderedHosts = []

    ' 1. Probe saved local host URL first if available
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
    udp = CreateObject("roDatagramSocket")
    if udp <> invalid then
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

        SendDiscoverBurst(udp, targets)

        timer = CreateObject("roTimespan")
        timer.Mark()
        secondBurstSent = false

        while timer.TotalMilliseconds() < 2200
            if not secondBurstSent and timer.TotalMilliseconds() > 650 then
                SendDiscoverBurst(udp, targets)
                secondBurstSent = true
            end if

            msg = wait(250, port)
            if msg <> invalid and type(msg) = "roSocketEvent" then
                if udp.IsReadable() then
                    raw = udp.ReceiveStr(4096)
                    if raw <> invalid and raw <> "" then
                        parsed = ParseJson(raw)
                        if parsed <> invalid and type(parsed) = "roAssociativeArray" then
                            if parsed.Lookup("service") = "lootstream-host" then
                                ProcessDiscoveredPayload(parsed, hostsById, orderedHosts)
                            end if
                        end if
                    end if
                end if
            end if
        end while
        udp.Close()
    end if

    m.top.result = {
        ok: true,
        hosts: orderedHosts,
        subnetPrefix: LsGetLocalSubnetPrefix()
    }
end sub

sub SendDiscoverBurst(udp as object, targets as object)
    for each t in targets
        udp.SetSendToAddress(t)
        udp.SendStr("LOOTSTREAM_DISCOVER")
    end for
end sub

sub ProcessDiscoveredPayload(payload as object, hostsById as object, orderedHosts as object)
    urls = payload.Lookup("urls")
    if urls = invalid or type(urls) <> "roArray" then return

    serverId = ""
    if payload.Lookup("serverId") <> invalid then serverId = payload.Lookup("serverId").ToStr()
    serverName = "LootStream PC"
    if payload.Lookup("serverName") <> invalid and payload.Lookup("serverName").ToStr() <> "" then
        serverName = payload.Lookup("serverName").ToStr()
    end if
    platform = "PC"
    if payload.Lookup("hostPlatform") <> invalid and payload.Lookup("hostPlatform").ToStr() <> "" then
        platform = payload.Lookup("hostPlatform").ToStr()
    end if

    for each rawUrl in urls
        v = LsValidateLocalHostUrl(rawUrl.ToStr(), 8765)
        if v.ok then
            probed = ProbeHostInfo(v.url, serverId, serverName, platform)
            if probed <> invalid then
                key = GetHostDedupKey(probed)
                if not hostsById.DoesExist(key) then
                    hostsById[key] = probed
                    orderedHosts.Push(probed)
                end if
                exit for
            end if
        end if
    end for
end sub

function ProbeHostInfo(localUrl as string, fallbackId as string, fallbackName as string, fallbackPlatform as string) as object
    resp = LsHttpGetJson(localUrl + "/api/info", "", 1800)
    if not resp.ok or resp.data = invalid or type(resp.data) <> "roAssociativeArray" then
        return invalid
    end if
    d = resp.data
    sId = fallbackId
    if d.Lookup("serverId") <> invalid and d.Lookup("serverId").ToStr() <> "" then sId = d.Lookup("serverId").ToStr()
    sName = fallbackName
    if d.Lookup("serverName") <> invalid and d.Lookup("serverName").ToStr() <> "" then sName = d.Lookup("serverName").ToStr()
    plat = fallbackPlatform
    if d.Lookup("hostPlatform") <> invalid and d.Lookup("hostPlatform").ToStr() <> "" then plat = d.Lookup("hostPlatform").ToStr()

    reqPin = false
    if d.Lookup("requiresPin") <> invalid then reqPin = (d.Lookup("requiresPin") = true)
    itemCount = 0
    if d.Lookup("itemCount") <> invalid then itemCount = d.Lookup("itemCount")
    ver = ""
    if d.Lookup("version") <> invalid then ver = d.Lookup("version").ToStr()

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

function GetHostDedupKey(hostObj as object) as string
    if hostObj.serverId <> invalid and hostObj.serverId <> "" then return hostObj.serverId
    return hostObj.url
end function
