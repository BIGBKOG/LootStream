sub Init()
    m.detailBackdrop = m.top.findNode("detailBackdrop")
    m.detailPoster = m.top.findNode("detailPoster")
    m.detailBadges = m.top.findNode("detailBadges")
    m.detailTitle = m.top.findNode("detailTitle")
    m.detailMeta = m.top.findNode("detailMeta")
    m.detailGenres = m.top.findNode("detailGenres")
    m.detailOverview = m.top.findNode("detailOverview")
    m.detailCredits = m.top.findNode("detailCredits")
    m.detailButtons = m.top.findNode("detailButtons")

    m.buttonActions = []
    m.detailButtons.observeField("buttonSelected", "OnDetailButtonSelected")
end sub

sub FocusButtons()
    m.detailButtons.setFocus(true)
end sub

sub OnItemChanged()
    it = m.top.item
    if it = invalid then return

    if it.mediaType = "AUDIO" then
        m.detailPoster.failedBitmapUri = "pkg:/images/audio-placeholder.png"
    else
        m.detailPoster.failedBitmapUri = "pkg:/images/poster-placeholder.png"
    end if
    m.detailPoster.uri = it.posterUrl
    m.detailBackdrop.uri = it.backdropUrl

    if it.mediaType = "LIVE_TV" then
        chNum = LsAsString(it.Lookup("channelNumber"))
        if chNum <> "" then
            m.detailTitle.text = "CH " + chNum + " — " + it.title
        else
            m.detailTitle.text = it.title
        end if

        liveMeta = ["● LIVE TV"]
        if it.genresText <> invalid and it.genresText <> "" then liveMeta.Push(it.genresText)
        nowTime = LsAsString(it.Lookup("nowPlayingTime"))
        if nowTime <> "" then liveMeta.Push(nowTime)
        m.detailMeta.text = LsJoin(liveMeta, "   •   ")

        nowTitle = LsAsString(it.Lookup("nowPlayingTitle"))
        if nowTitle <> "" then
            m.detailGenres.text = "NOW PLAYING: " + nowTitle
        else
            m.detailGenres.text = it.genresText
        end if

        ov = it.overview
        if ov = invalid or ov = "" then ov = "Live TV channel streamed from your local LootStream host."
        m.detailOverview.text = ov

        upText = LsAsString(it.Lookup("upcomingText"))
        if upText <> "" then
            m.detailCredits.text = "UP NEXT: " + upText
        else
            m.detailCredits.text = "Tip: While watching Live TV, press UP or DOWN to switch channels."
        end if

        liveBadges = ["● LIVE"]
        if it.isFavorite = true then liveBadges.Push("★ Favorite Channel")
        if it.isRecording = true then liveBadges.Push("● Recording on Host")
        m.detailBadges.text = LsJoin(liveBadges, "   •   ")

        btnLabels = ["Watch Live"]
        m.buttonActions = ["PLAY_START"]
        if it.isFavorite = true then
            btnLabels.Push("Remove Favorite Channel")
        else
            btnLabels.Push("Favorite Channel")
        end if
        m.buttonActions.Push("TOGGLE_FAV")
        btnLabels.Push("Back")
        m.buttonActions.Push("CLOSE")

        m.detailButtons.buttons = btnLabels
        m.detailButtons.setFocus(true)
        return
    end if

    titleText = it.title
    if it.seriesName <> invalid and it.seriesName <> "" and it.episodeBadge <> "" then
        titleText = it.seriesName + " (" + it.episodeBadge + ") — " + it.title
    end if
    m.detailTitle.text = titleText

    metaParts = []
    if it.releaseYear <> invalid and it.releaseYear > 0 then metaParts.Push(it.releaseYear.ToStr())
    if it.contentRating <> invalid and it.contentRating <> "" then metaParts.Push(it.contentRating)
    if it.communityRating <> invalid and it.communityRating <> "" then metaParts.Push("★ " + it.communityRating)
    durStr = LsFormatDurationMs(it.durationMs)
    if durStr <> "" then metaParts.Push(durStr)
    if it.codecBadge <> invalid and it.codecBadge <> "" then metaParts.Push(it.codecBadge)
    if it.hasSubtitles = true then metaParts.Push("Subtitles: " + it.subtitleLabel)
    m.detailMeta.text = LsJoin(metaParts, "   •   ")

    m.detailGenres.text = it.genresText

    ov = it.overview
    if ov = invalid or ov = "" then ov = "Streamed directly from your local LootStream host."
    m.detailOverview.text = ov

    credParts = []
    if it.director <> invalid and it.director <> "" then credParts.Push("Director: " + it.director)
    if it.castText <> invalid and it.castText <> "" then credParts.Push("Cast: " + it.castText)
    m.detailCredits.text = LsJoin(credParts, "   |   ")

    badgeLines = []
    if it.isFavorite = true then badgeLines.Push("★ Favorite")
    if it.watchStatus = "WATCHED" then
        badgeLines.Push("✓ Watched")
    else if it.playbackPositionMs <> invalid and it.playbackPositionMs > 10000 then
        badgeLines.Push("▶ Resume at " + LsFormatClockSec(Int(it.playbackPositionMs / 1000)))
    end if
    m.detailBadges.text = LsJoin(badgeLines, "   •   ")

    ' Build action button labels & codes
    btnLabels = []
    m.buttonActions = []

    if it.mediaType = "DVR_RECORDING" then
        btnLabels.Push("Play Recording")
        m.buttonActions.Push("PLAY_START")
        btnLabels.Push("Back")
        m.buttonActions.Push("CLOSE")
        m.detailButtons.buttons = btnLabels
        m.detailButtons.setFocus(true)
        return
    end if

    hasResume = (it.playbackPositionMs <> invalid and it.playbackPositionMs > 10000 and it.watchStatus <> "WATCHED")
    if hasResume then
        btnLabels.Push("Resume from " + LsFormatClockSec(Int(it.playbackPositionMs / 1000)))
        m.buttonActions.Push("RESUME")
        btnLabels.Push("Play from Beginning")
        m.buttonActions.Push("PLAY_START")
    else
        if it.mediaType = "GAME" then
            btnLabels.Push("Play on TV (Phone QR)")
        else if it.mediaType = "AUDIO" then
            btnLabels.Push("Play Track")
        else
            btnLabels.Push("Play")
        end if
        m.buttonActions.Push("PLAY_START")
    end if

    if it.isFavorite = true then
        btnLabels.Push("Remove from Favorites")
    else
        btnLabels.Push("Add to Favorites")
    end if
    m.buttonActions.Push("TOGGLE_FAV")

    if it.watchStatus = "WATCHED" then
        btnLabels.Push("Mark as Unwatched")
    else
        btnLabels.Push("Mark as Watched")
    end if
    m.buttonActions.Push("TOGGLE_WATCHED")

    btnLabels.Push("Back")
    m.buttonActions.Push("CLOSE")

    m.detailButtons.buttons = btnLabels
    m.detailButtons.setFocus(true)
end sub

sub OnDetailButtonSelected()
    idx = m.detailButtons.buttonSelected
    if idx < 0 or idx >= m.buttonActions.Count() then return
    act = m.buttonActions[idx]
    it = m.top.item
    if it = invalid then return

    if act = "RESUME" then
        m.top.requestPlay = { item: it, fromBeginning: false }
    else if act = "PLAY_START" then
        m.top.requestPlay = { item: it, fromBeginning: true }
    else if act = "TOGGLE_FAV" then
        m.top.requestToggleFavorite = it
    else if act = "TOGGLE_WATCHED" then
        m.top.requestToggleWatched = it
    else if act = "CLOSE" then
        m.top.requestClose = true
    end if
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "back" then
        m.top.requestClose = true
        return true
    else if key = "play" then
        it = m.top.item
        if it <> invalid then
            m.top.requestPlay = { item: it, fromBeginning: false }
            return true
        end if
    end if
    return false
end function
