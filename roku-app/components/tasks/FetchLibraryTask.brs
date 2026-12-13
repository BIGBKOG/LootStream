sub Init()
    m.top.functionName = "RunFetch"
end sub

sub RunFetch()
    rawUrl = ""
    if m.top.hostUrl <> invalid then rawUrl = m.top.hostUrl.Trim()
    token = ""
    if m.top.token <> invalid then token = m.top.token.Trim()

    validated = LsValidateLocalHostUrl(rawUrl, 8765)
    if not validated.ok then
        m.top.result = {
            ok: false,
            unauthorized: false,
            error: validated.error
        }
        return
    end if
    localUrl = validated.url

    resp = LsHttpGetJsonResilient(localUrl, "/api/library", token, 8000)
    if resp.ok and resp.DoesExist("effectiveUrl") and LsAsString(resp.effectiveUrl) <> "" then
        healedSchemeUrl = LsAsString(resp.effectiveUrl)
        if healedSchemeUrl <> localUrl then
            localUrl = healedSchemeUrl
            savedCfg0 = LsLoadSavedHostConfig()
            if savedCfg0 <> invalid then
                LsSaveHostConfig(localUrl, token, savedCfg0.serverId, savedCfg0.serverName, savedCfg0.hostPlatform)
            end if
        end if
    end if

    ' Self-healing DHCP IP reconnect: if saved IP is unreachable, scan UDP :8766 for matching host
    if (not resp.ok or resp.data = invalid or type(resp.data) <> "roAssociativeArray") and resp.statusCode <> 401 then
        savedCfg = LsLoadSavedHostConfig()
        savedServerId = ""
        savedServerName = ""
        savedPlatform = "PC"
        if savedCfg <> invalid then
            savedServerId = savedCfg.serverId
            savedServerName = savedCfg.serverName
            if savedCfg.hostPlatform <> "" then savedPlatform = savedCfg.hostPlatform
        end if
        if savedServerId <> "" or savedServerName <> "" then
            subnetPrefix = LsGetLocalSubnetPrefix()
            udpPayloads = LsUdpDiscoverHostsRaw(1400)
            for each up in udpPayloads
                pSid = LsAsString(up.Lookup("serverId"))
                pSname = LsAsString(up.Lookup("serverName"))
                pPlat = LsAsString(up.Lookup("hostPlatform"))
                if pPlat = "" then pPlat = savedPlatform
                isMatch = false
                if savedServerId <> "" and pSid = savedServerId then
                    isMatch = true
                else if savedServerId = "" and savedServerName <> "" and LCase(pSname) = LCase(savedServerName) then
                    isMatch = true
                end if
                if isMatch then
                    pUrls = up.Lookup("urls")
                    if pUrls <> invalid and type(pUrls) = "roArray" then
                        orderedCandUrls = []
                        fallbackCandUrls = []
                        for each ru in pUrls
                            vu = LsValidateLocalHostUrl(LsAsString(ru), 8765)
                            if vu.ok then
                                if subnetPrefix <> "" and Instr(1, vu.url, subnetPrefix) > 0 then
                                    orderedCandUrls.Push(vu.url)
                                else
                                    fallbackCandUrls.Push(vu.url)
                                end if
                            end if
                        end for
                        for each fu in fallbackCandUrls
                            orderedCandUrls.Push(fu)
                        end for
                        for each cu in orderedCandUrls
                            if cu <> localUrl and LsSwapHttpScheme(cu) <> localUrl then
                                healedResp = LsHttpGetJsonResilient(cu, "/api/library", token, 6000)
                                if healedResp.ok and healedResp.data <> invalid and type(healedResp.data) = "roAssociativeArray" then
                                    effUrl = LsAsString(healedResp.Lookup("effectiveUrl"))
                                    if effUrl = "" then effUrl = cu
                                    localUrl = effUrl
                                    resp = healedResp
                                    LsSaveHostConfig(localUrl, token, savedServerId, pSname, pPlat)
                                    exit for
                                end if
                            end if
                        end for
                    end if
                end if
                if resp.ok then exit for
            end for
        end if
    end if

    if not resp.ok or resp.data = invalid or type(resp.data) <> "roAssociativeArray" then
        m.top.result = {
            ok: false,
            unauthorized: (resp.statusCode = 401),
            statusCode: resp.statusCode,
            error: resp.error
        }
        return
    end if

    data = resp.data
    rawItems = data.Lookup("items")
    if rawItems = invalid or type(rawItems) <> "roArray" then rawItems = []

    profiles = data.Lookup("profiles")
    if profiles = invalid or type(profiles) <> "roArray" then profiles = []
    activeProfileId = LsAsString(data.Lookup("activeProfileId"))

    activeProfileName = "Default"
    activeMaxRating = "NC-17"
    for each prof in profiles
        if type(prof) = "roAssociativeArray" then
            pid = LsAsString(prof.Lookup("id"))
            if pid = activeProfileId or (activeProfileId = "" and prof.Lookup("isDefault") = true) then
                pName = LsAsString(prof.Lookup("name"))
                if pName <> "" then activeProfileName = pName
                pMax = LsAsString(prof.Lookup("maxRating"))
                if pMax <> "" then activeMaxRating = pMax
            end if
        end if
    end for

    serverName = LsAsString(data.Lookup("serverName"))
    if serverName = "" then serverName = "LootStream PC"
    serverId = LsAsString(data.Lookup("serverId"))

    itemsOut = []
    skippedGamesCount = 0

    for each raw in rawItems
        if type(raw) = "roAssociativeArray" then
            mType = UCase(LsAsString(raw.Lookup("mediaType")))
            if mType = "" then mType = "VIDEO"

            cRating = LsAsString(raw.Lookup("contentRating"))
            if mType = "GAME" or IsContentAllowedByRating(cRating, activeMaxRating) then
                itemObj = NormalizeMediaItem(raw, mType, localUrl, token)
                itemsOut.Push(itemObj)
            end if
        end if
    end for

    m.top.result = {
        ok: true,
        hostUrl: localUrl,
        serverId: serverId,
        serverName: serverName,
        profiles: profiles,
        activeProfileId: activeProfileId,
        activeProfileName: activeProfileName,
        activeMaxRating: activeMaxRating,
        items: itemsOut,
        skippedGamesCount: skippedGamesCount
    }
end sub

function NormalizeMediaItem(raw as object, mType as string, localUrl as string, token as string) as object
    id = LsAsString(raw.Lookup("id"))

    title = LsAsString(raw.Lookup("title"))
    if title = "" then title = "Untitled"

    subtitle = LsAsString(raw.Lookup("subtitle"))
    overview = LsAsString(raw.Lookup("overview"))
    seriesName = LsAsString(raw.Lookup("seriesName"))
    romSystem = LCase(LsAsString(raw.Lookup("romSystem")))
    syncKey = LsAsString(raw.Lookup("syncKey"))

    seasonNum = LsToInt(raw.Lookup("seasonNumber"), 0)
    epNum = LsToInt(raw.Lookup("episodeNumber"), 0)

    epBadge = ""
    if seasonNum > 0 or epNum > 0 then
        sStr = seasonNum.ToStr()
        if seasonNum < 10 then sStr = "0" + sStr
        eStr = epNum.ToStr()
        if epNum < 10 then eStr = "0" + eStr
        epBadge = "S" + sStr + "E" + eStr
    end if

    codecBadge = LsAsString(raw.Lookup("codecBadge"))
    if mType = "GAME" and codecBadge = "" then
        if romSystem = "snes" then
            codecBadge = "SNES"
        else
            codecBadge = "NES"
        end if
    end if

    relStream = LsAsString(raw.Lookup("streamUrl"))
    if relStream = "" then relStream = "/api/stream/" + LsUrlEncode(id)
    streamUrl = LsBuildAuthedUrl(localUrl, relStream, token)
    streamFormat = LsDetectStreamFormat(relStream, codecBadge, mType)

    rawPoster = LsAsString(raw.Lookup("posterUrl"))
    if rawPoster = "" then rawPoster = LsAsString(raw.Lookup("seriesPosterUrl"))
    if rawPoster <> "" then
        posterUrl = LsBuildAuthedUrl(localUrl, rawPoster, token)
    else if mType = "AUDIO" then
        posterUrl = "pkg:/images/audio-placeholder.png"
    else
        posterUrl = "pkg:/images/poster-placeholder.png"
    end if

    rawBackdrop = LsAsString(raw.Lookup("backdropUrl"))
    if rawBackdrop <> "" then
        backdropUrl = LsBuildAuthedUrl(localUrl, rawBackdrop, token)
    else
        backdropUrl = posterUrl
    end if

    hasSubs = (raw.Lookup("hasSubtitles") = true)
    subUrl = ""
    subLabel = ""
    if hasSubs then
        subUrl = LsBuildAuthedUrl(localUrl, "/api/items/" + LsUrlEncode(id) + "/subtitles?format=srt", token)
        subLabel = LsAsString(raw.Lookup("subtitleLabel"))
        if subLabel = "" then subLabel = "Subtitles"
    end if

    durationMs = 0
    if raw.Lookup("durationMs") <> invalid then durationMs = raw.Lookup("durationMs")
    posMs = 0
    if raw.Lookup("playbackPositionMs") <> invalid then posMs = raw.Lookup("playbackPositionMs")

    releaseYear = LsToInt(raw.Lookup("releaseYear"), 0)
    commRating = LsAsString(raw.Lookup("communityRating"))
    contentRating = LsAsString(raw.Lookup("contentRating"))

    genresText = ""
    gList = raw.Lookup("genres")
    if gList <> invalid and type(gList) = "roArray" and gList.Count() > 0 then
        gParts = []
        for each g in gList
            gs = LsAsString(g)
            if gs <> "" then gParts.Push(gs)
        end for
        genresText = LsJoin(gParts, ", ")
    end if

    castText = ""
    cList = raw.Lookup("cast")
    if cList <> invalid and type(cList) = "roArray" and cList.Count() > 0 then
        cParts = []
        maxCast = 5
        for each cName in cList
            cs = LsAsString(cName)
            if cs <> "" then
                cParts.Push(cs)
                if cParts.Count() >= maxCast then exit for
            end if
        end for
        castText = LsJoin(cParts, ", ")
    end if

    director = LsAsString(raw.Lookup("director"))

    isFav = (raw.Lookup("isFavorite") = true)
    watchStatus = UCase(LsAsString(raw.Lookup("watchStatus")))
    if watchStatus = "" then watchStatus = "UNWATCHED"
    playCount = LsToInt(raw.Lookup("playCount"), 0)
    addedAt = 0
    if raw.Lookup("addedAt") <> invalid then addedAt = raw.Lookup("addedAt")
    lastPlayedAt = 0
    if raw.Lookup("lastPlayedAt") <> invalid then lastPlayedAt = raw.Lookup("lastPlayedAt")

    return {
        id: id,
        title: title,
        subtitle: subtitle,
        overview: overview,
        mediaType: mType,
        romSystem: romSystem,
        syncKey: syncKey,
        seriesName: seriesName,
        seasonNumber: seasonNum,
        episodeNumber: epNum,
        episodeBadge: epBadge,
        codecBadge: codecBadge,
        streamUrl: streamUrl,
        streamFormat: streamFormat,
        posterUrl: posterUrl,
        backdropUrl: backdropUrl,
        hasSubtitles: hasSubs,
        subtitleUrl: subUrl,
        subtitleLabel: subLabel,
        durationMs: durationMs,
        playbackPositionMs: posMs,
        releaseYear: releaseYear,
        communityRating: commRating,
        contentRating: contentRating,
        genresText: genresText,
        castText: castText,
        director: director,
        isFavorite: isFav,
        watchStatus: watchStatus,
        playCount: playCount,
        addedAt: addedAt,
        lastPlayedAt: lastPlayedAt
    }
end function

function RatingRank(raw as string) as integer
    r = UCase(raw.Trim())
    if r = "G" or r = "TV-G" or r = "TV-Y" or r = "TV-Y7" then return 1
    if r = "PG" or r = "TV-PG" then return 2
    if r = "PG-13" or r = "PG13" or r = "TV-14" then return 3
    if r = "R" or r = "TV-MA" then return 4
    if r = "NC-17" or r = "NC17" or r = "X" then return 5
    return 0
end function

function IsContentAllowedByRating(itemRating as string, maxRating as string) as boolean
    limitRank = RatingRank(maxRating)
    if limitRank <= 0 then limitRank = 5
    itemRank = RatingRank(itemRating)
    if itemRank <= 0 then return true
    return itemRank <= limitRank
end function
