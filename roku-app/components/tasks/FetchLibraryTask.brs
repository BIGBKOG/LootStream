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

    resp = LsHttpGetJson(localUrl + "/api/library", token, 9000)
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
    activeProfileId = ""
    if data.Lookup("activeProfileId") <> invalid then activeProfileId = data.Lookup("activeProfileId").ToStr()

    activeProfileName = "Default"
    activeMaxRating = "NC-17"
    for each prof in profiles
        if type(prof) = "roAssociativeArray" then
            pid = ""
            if prof.Lookup("id") <> invalid then pid = prof.Lookup("id").ToStr()
            if pid = activeProfileId or (activeProfileId = "" and prof.Lookup("isDefault") = true) then
                if prof.Lookup("name") <> invalid then activeProfileName = prof.Lookup("name").ToStr()
                if prof.Lookup("maxRating") <> invalid then activeMaxRating = prof.Lookup("maxRating").ToStr()
            end if
        end if
    end for

    serverName = "LootStream PC"
    if data.Lookup("serverName") <> invalid and data.Lookup("serverName").ToStr() <> "" then
        serverName = data.Lookup("serverName").ToStr()
    end if
    serverId = ""
    if data.Lookup("serverId") <> invalid then serverId = data.Lookup("serverId").ToStr()

    itemsOut = []
    skippedGamesCount = 0

    for each raw in rawItems
        if type(raw) = "roAssociativeArray" then
            mType = "VIDEO"
            if raw.Lookup("mediaType") <> invalid and raw.Lookup("mediaType").ToStr() <> "" then
                mType = UCase(raw.Lookup("mediaType").ToStr())
            end if

            if mType = "GAME" then
                skippedGamesCount = skippedGamesCount + 1
            else
                cRating = ""
                if raw.Lookup("contentRating") <> invalid then cRating = raw.Lookup("contentRating").ToStr()
                if IsContentAllowedByRating(cRating, activeMaxRating) then
                    itemObj = NormalizeMediaItem(raw, mType, localUrl, token)
                    itemsOut.Push(itemObj)
                end if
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
    id = ""
    if raw.Lookup("id") <> invalid then id = raw.Lookup("id").ToStr()

    title = "Untitled"
    if raw.Lookup("title") <> invalid and raw.Lookup("title").ToStr() <> "" then title = raw.Lookup("title").ToStr()

    subtitle = ""
    if raw.Lookup("subtitle") <> invalid then subtitle = raw.Lookup("subtitle").ToStr()

    overview = ""
    if raw.Lookup("overview") <> invalid then overview = raw.Lookup("overview").ToStr()

    seriesName = ""
    if raw.Lookup("seriesName") <> invalid then seriesName = raw.Lookup("seriesName").ToStr()

    seasonNum = 0
    if raw.Lookup("seasonNumber") <> invalid and type(raw.Lookup("seasonNumber")) <> "roInvalid" then
        seasonNum = Int(raw.Lookup("seasonNumber"))
    end if
    epNum = 0
    if raw.Lookup("episodeNumber") <> invalid and type(raw.Lookup("episodeNumber")) <> "roInvalid" then
        epNum = Int(raw.Lookup("episodeNumber"))
    end if

    epBadge = ""
    if seasonNum > 0 or epNum > 0 then
        sStr = seasonNum.ToStr()
        if seasonNum < 10 then sStr = "0" + sStr
        eStr = epNum.ToStr()
        if epNum < 10 then eStr = "0" + eStr
        epBadge = "S" + sStr + "E" + eStr
    end if

    codecBadge = ""
    if raw.Lookup("codecBadge") <> invalid then codecBadge = raw.Lookup("codecBadge").ToStr()

    relStream = "/api/stream/" + LsUrlEncode(id)
    if raw.Lookup("streamUrl") <> invalid and raw.Lookup("streamUrl").ToStr() <> "" then
        relStream = raw.Lookup("streamUrl").ToStr()
    end if
    streamUrl = LsBuildAuthedUrl(localUrl, relStream, token)
    streamFormat = LsDetectStreamFormat(relStream, codecBadge, mType)

    rawPoster = ""
    if raw.Lookup("posterUrl") <> invalid then rawPoster = raw.Lookup("posterUrl").ToStr()
    if rawPoster = "" and raw.Lookup("seriesPosterUrl") <> invalid then rawPoster = raw.Lookup("seriesPosterUrl").ToStr()
    if rawPoster <> "" then
        posterUrl = LsBuildAuthedUrl(localUrl, rawPoster, token)
    else if mType = "AUDIO" then
        posterUrl = "pkg:/images/audio-placeholder.png"
    else
        posterUrl = "pkg:/images/poster-placeholder.png"
    end if

    rawBackdrop = ""
    if raw.Lookup("backdropUrl") <> invalid then rawBackdrop = raw.Lookup("backdropUrl").ToStr()
    backdropUrl = ""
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
        if raw.Lookup("subtitleLabel") <> invalid then subLabel = raw.Lookup("subtitleLabel").ToStr()
        if subLabel = "" then subLabel = "Subtitles"
    end if

    durationMs = 0
    if raw.Lookup("durationMs") <> invalid then durationMs = raw.Lookup("durationMs")
    posMs = 0
    if raw.Lookup("playbackPositionMs") <> invalid then posMs = raw.Lookup("playbackPositionMs")

    releaseYear = 0
    if raw.Lookup("releaseYear") <> invalid and type(raw.Lookup("releaseYear")) <> "roInvalid" then
        releaseYear = Int(raw.Lookup("releaseYear"))
    end if

    commRating = ""
    if raw.Lookup("communityRating") <> invalid and type(raw.Lookup("communityRating")) <> "roInvalid" then
        commRating = raw.Lookup("communityRating").ToStr()
    end if

    contentRating = ""
    if raw.Lookup("contentRating") <> invalid then contentRating = raw.Lookup("contentRating").ToStr()

    genresText = ""
    gList = raw.Lookup("genres")
    if gList <> invalid and type(gList) = "roArray" and gList.Count() > 0 then
        gParts = []
        for each g in gList
            if g <> invalid and g.ToStr() <> "" then gParts.Push(g.ToStr())
        end for
        genresText = gParts.Join(", ")
    end if

    castText = ""
    cList = raw.Lookup("cast")
    if cList <> invalid and type(cList) = "roArray" and cList.Count() > 0 then
        cParts = []
        maxCast = 5
        for each cName in cList
            if cName <> invalid and cName.ToStr() <> "" then
                cParts.Push(cName.ToStr())
                if cParts.Count() >= maxCast then exit for
            end if
        end for
        castText = cParts.Join(", ")
    end if

    director = ""
    if raw.Lookup("director") <> invalid then director = raw.Lookup("director").ToStr()

    isFav = (raw.Lookup("isFavorite") = true)
    watchStatus = "UNWATCHED"
    if raw.Lookup("watchStatus") <> invalid and raw.Lookup("watchStatus").ToStr() <> "" then
        watchStatus = UCase(raw.Lookup("watchStatus").ToStr())
    end if
    playCount = 0
    if raw.Lookup("playCount") <> invalid then playCount = Int(raw.Lookup("playCount"))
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
