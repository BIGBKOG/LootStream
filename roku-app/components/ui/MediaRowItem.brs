sub Init()
    m.focusFrame = m.top.findNode("focusFrame")
    m.cardBg = m.top.findNode("cardBg")
    m.poster = m.top.findNode("poster")
    m.topLeftBg = m.top.findNode("topLeftBg")
    m.topLeftLabel = m.top.findNode("topLeftLabel")
    m.topRightBg = m.top.findNode("topRightBg")
    m.topRightLabel = m.top.findNode("topRightLabel")
    m.progressTrack = m.top.findNode("progressTrack")
    m.progressFill = m.top.findNode("progressFill")
    m.titleLabel = m.top.findNode("titleLabel")
    m.metaLabel = m.top.findNode("metaLabel")
end sub

sub OnContentSet()
    node = m.top.itemContent
    if node = invalid then return

    data = invalid
    if node.hasField("mediaData") then data = node.mediaData
    if data = invalid or type(data) <> "roAssociativeArray" then return

    m.titleLabel.text = data.title

    if data.mediaType = "AUDIO" then
        m.poster.failedBitmapUri = "pkg:/images/audio-placeholder.png"
    else
        m.poster.failedBitmapUri = "pkg:/images/poster-placeholder.png"
    end if
    m.poster.uri = data.posterUrl

    ' Build concise meta line
    metaParts = []
    if data.episodeBadge <> invalid and data.episodeBadge <> "" then
        metaParts.Push(data.episodeBadge)
    else if data.releaseYear <> invalid and data.releaseYear > 0 then
        metaParts.Push(data.releaseYear.ToStr())
    end if
    if data.mediaType <> invalid and data.mediaType <> "" then
        if data.mediaType = "AUDIO" then
            metaParts.Push("MUSIC")
        else if data.mediaType = "GAME" then
            metaParts.Push("GAME")
        else if data.mediaType = "EPISODE" then
            metaParts.Push("EPISODE")
        else if data.mediaType = "SERIES" then
            metaParts.Push("SERIES")
        else if data.mediaType = "MOVIE" then
            metaParts.Push("MOVIE")
        else
            metaParts.Push("VIDEO")
        end if
    end if
    if data.codecBadge <> invalid and data.codecBadge <> "" then
        metaParts.Push(data.codecBadge)
    end if
    m.metaLabel.text = LsJoin(metaParts, "  •  ")

    ' Top-left badge: Episode code or codec
    badgeText = ""
    if data.episodeBadge <> invalid and data.episodeBadge <> "" then
        badgeText = data.episodeBadge
    else if data.codecBadge <> invalid and data.codecBadge <> "" then
        badgeText = data.codecBadge
    end if
    if badgeText <> "" then
        m.topLeftLabel.text = badgeText
        m.topLeftBg.visible = true
        m.topLeftLabel.visible = true
    else
        m.topLeftBg.visible = false
        m.topLeftLabel.visible = false
    end if

    ' Top-right badge: Favorite star or Watched check
    if data.isFavorite = true then
        m.topRightLabel.text = "★"
        m.topRightLabel.color = "0xFFD15CFF"
        m.topRightBg.visible = true
        m.topRightLabel.visible = true
    else if data.watchStatus = "WATCHED" then
        m.topRightLabel.text = "✓"
        m.topRightLabel.color = "0x00FF87FF"
        m.topRightBg.visible = true
        m.topRightLabel.visible = true
    else
        m.topRightBg.visible = false
        m.topRightLabel.visible = false
    end if

    ' Progress bar when partially watched
    dur = 0
    posMs = 0
    if data.durationMs <> invalid then dur = data.durationMs
    if data.playbackPositionMs <> invalid then posMs = data.playbackPositionMs
    if dur > 0 and posMs > 0 and data.watchStatus <> "WATCHED" then
        ratio = posMs / dur
        if ratio > 1.0 then ratio = 1.0
        if ratio < 0.04 then ratio = 0.04
        m.progressTrack.visible = true
        m.progressFill.width = Int(252 * ratio)
        m.progressFill.visible = true
    else
        m.progressTrack.visible = false
        m.progressFill.visible = false
    end if
end sub

sub OnFocusChanged()
    fp = m.top.focusPercent
    rfp = m.top.rowFocusPercent
    combined = fp * rfp
    if combined < 0 then combined = 0
    if combined > 1 then combined = 1
    m.focusFrame.opacity = combined
    if combined > 0.5 then
        m.cardBg.color = "0x1E2E52FF"
        m.titleLabel.color = "0x00E5FFFF"
    else
        m.cardBg.color = "0x14203CFF"
        m.titleLabel.color = "0xF1F5F9FF"
    end if
end sub
