sub Init()
    m.hostInfoLabel = m.top.findNode("hostInfoLabel")
    m.heroBackdrop = m.top.findNode("heroBackdrop")
    m.heroTitle = m.top.findNode("heroTitle")
    m.heroMeta = m.top.findNode("heroMeta")
    m.heroOverview = m.top.findNode("heroOverview")
    m.heroHint = m.top.findNode("heroHint")
    m.mediaRowList = m.top.findNode("mediaRowList")
    m.emptyStateLabel = m.top.findNode("emptyStateLabel")
    m.dvrRecPill = m.top.findNode("dvrRecPill")
    m.dvrRecLabel = m.top.findNode("dvrRecLabel")
    m.liveTvRecDot = m.top.findNode("liveTvRecDot")
    m.dvrRecPulseAnim = m.top.findNode("dvrRecPulseAnim")

    m.toolbarIds = [
        "btnTabAll",
        "btnTabLiveTv",
        "btnTabMovies",
        "btnTabShows",
        "btnTabMusic",
        "btnTabGames",
        "btnTabFavs",
        "btnSearch",
        "btnProfile",
        "btnRefresh",
        "btnSwitchHost"
    ]
    m.toolbarItems = []
    for each bid in m.toolbarIds
        m.toolbarItems.Push({
            group: m.top.findNode(bid),
            focusRing: m.top.findNode(bid + "Focus"),
            bg: m.top.findNode(bid + "Bg"),
            ind: m.top.findNode(bid + "Ind"),
            lbl: m.top.findNode(bid + "Lbl")
        })
    end for
    m.toolbarIdx = 0

    m.mediaRowList.observeField("rowItemFocused", "OnRowItemFocused")
    m.mediaRowList.observeField("rowItemSelected", "OnRowItemSelected")
    m.mediaRowList.observeField("focusedChild", "OnFocusUpdated")

    m.rowsData = []
    if m.mediaRowList.rowLabelFont <> invalid then m.mediaRowList.rowLabelFont.size = 32
    UpdateToolbarHighlight()
end sub

sub FocusContent()
    if m.rowsData.Count() > 0 then
        m.mediaRowList.setFocus(true)
    else
        m.toolbarItems[m.toolbarIdx].group.setFocus(true)
    end if
    UpdateToolbarHighlight()
end sub

sub SelectLiveTvTab()
    m.toolbarIdx = 1
    SetFilterAndRefresh("LIVE_TV")
    FocusContent()
end sub

sub OnFocusUpdated()
    UpdateToolbarHighlight()
end sub

sub OnHeaderInfoChanged()
    sName = m.top.serverName
    if sName = "" then sName = "LootStream PC"
    hUrl = m.top.hostUrl
    m.hostInfoLabel.text = "LOCAL LAN  •  " + sName + " (" + hUrl + ")"

    profName = m.top.activeProfileName
    if profName <> "" then
        if Len(profName) > 12 then profName = Left(profName, 11) + "..."
        m.toolbarItems[8].lbl.text = profName
    else
        m.toolbarItems[8].lbl.text = "Profile"
    end if
end sub

sub OnLibraryDataChanged()
    RebuildRows()
end sub

sub OnDvrStatusChanged()
    cnt = m.top.activeDvrCount
    if cnt > 0 then
        if cnt > 1 then
            m.dvrRecLabel.text = "DVR REC (" + cnt.ToStr() + ")"
        else
            m.dvrRecLabel.text = "DVR RECORDING"
        end if
        m.dvrRecPill.visible = true
        m.liveTvRecDot.visible = true
        m.dvrRecPulseAnim.control = "start"
    else
        m.dvrRecPulseAnim.control = "stop"
        m.dvrRecPill.visible = false
        m.liveTvRecDot.visible = false
    end if
end sub

sub SetFilterAndRefresh(filterCode as string)
    m.top.activeFilter = filterCode
    UpdateToolbarHighlight()
    RebuildRows()
end sub

sub UpdateToolbarHighlight()
    f = UCase(m.top.activeFilter)
    tabMap = ["ALL", "LIVE_TV", "MOVIES", "SHOWS", "MUSIC", "GAMES", "FAVORITES"]
    sq = m.top.searchQuery
    hasSearch = (sq <> invalid and sq.Trim() <> "")
    if hasSearch then
        sqShort = sq.Trim()
        if Len(sqShort) > 10 then sqShort = Left(sqShort, 9) + "..."
        m.toolbarItems[7].lbl.text = "Clear: " + sqShort
    else
        m.toolbarItems[7].lbl.text = "Search"
    end if

    for i = 0 to m.toolbarItems.Count() - 1
        item = m.toolbarItems[i]
        isFocused = item.group.hasFocus()
        isActiveTab = (i <= 6 and tabMap[i] = f)

        if i <= 6 then
            item.ind.visible = isActiveTab
        else if i = 7 then
            item.ind.visible = hasSearch
        end if

        if isFocused then
            item.focusRing.opacity = 1.0
            item.bg.color = "0x00E5FFFF"
            item.lbl.color = "0x0C1429FF"
        else
            item.focusRing.opacity = 0.0
            if isActiveTab then
                item.bg.color = "0x1B2B4EFF"
                if i = 1 then
                    item.lbl.color = "0xFF6B8BFF"
                else
                    item.lbl.color = "0x00FF87FF"
                end if
            else if i = 1 then
                item.bg.color = "0x14203CFF"
                item.lbl.color = "0xFF6B8BFF"
            else if i = 7 and hasSearch then
                item.bg.color = "0x1B2B4EFF"
                item.lbl.color = "0x00E5FFFF"
            else if i = 8 then
                item.bg.color = "0x14203CFF"
                item.lbl.color = "0xB066FFFF"
            else if i = 9 then
                item.bg.color = "0x14203CFF"
                item.lbl.color = "0x00FF87FF"
            else
                item.bg.color = "0x14203CFF"
                item.lbl.color = "0xCBD5E1FF"
            end if
        end if
    end for
end sub

sub RebuildRows()
    items = m.top.allItems
    if items = invalid then items = []
    liveList = m.top.liveChannels
    if liveList = invalid then liveList = []
    dvrList = m.top.dvrRecordings
    if dvrList = invalid then dvrList = []

    filterMode = UCase(m.top.activeFilter)
    query = ""
    if m.top.searchQuery <> invalid then query = LCase(m.top.searchQuery.Trim())

    filtered = []
    for each it in items
        if MatchesFilter(it, filterMode, query) then
            filtered.Push(it)
        end if
    end for

    filteredLive = []
    favLive = []
    for each ch in liveList
        if MatchesLiveQuery(ch, query) then
            filteredLive.Push(ch)
            if ch.isFavorite = true then favLive.Push(ch)
        end if
    end for

    filteredDvr = []
    for each rec in dvrList
        if MatchesLiveQuery(rec, query) then
            filteredDvr.Push(rec)
        end if
    end for

    continueRow = []
    moviesRow = []
    showsRow = []
    gamesRow = []
    videosRow = []
    musicRow = []
    favRow = []

    for each it in filtered
        posMs = 0
        if it.playbackPositionMs <> invalid then posMs = it.playbackPositionMs
        if (it.watchStatus = "IN_PROGRESS" or (posMs > 10000 and it.watchStatus <> "WATCHED")) then
            continueRow.Push(it)
        end if
        if it.isFavorite = true then favRow.Push(it)

        mt = it.mediaType
        if mt = "MOVIE" then
            moviesRow.Push(it)
        else if mt = "SERIES" or mt = "EPISODE" then
            showsRow.Push(it)
        else if mt = "GAME" then
            gamesRow.Push(it)
        else if mt = "AUDIO" then
            musicRow.Push(it)
        else
            videosRow.Push(it)
        end if
    end for

    root = CreateObject("roSGNode", "ContentNode")
    m.rowsData = []

    if filterMode = "ALL" then
        AppendCategoryRow(root, "Continue Watching", continueRow)
        AppendCategoryRow(root, "Live TV Channels", filteredLive)
        AppendCategoryRow(root, "DVR Recordings", filteredDvr)
        AppendCategoryRow(root, "Movies", moviesRow)
        AppendCategoryRow(root, "TV Shows & Episodes", showsRow)
        AppendCategoryRow(root, "Retro Games (Phone QR)", gamesRow)
        AppendCategoryRow(root, "Videos", videosRow)
        AppendCategoryRow(root, "Music & Audio", musicRow)
        AppendCategoryRow(root, "Favorites", favRow)
    else if filterMode = "LIVE_TV" then
        AppendCategoryRow(root, "Favorite Live Channels", favLive)
        AppendLiveChannelGroups(root, filteredLive)
        AppendCategoryRow(root, "DVR Recordings", filteredDvr)
    else if filterMode = "MOVIES" then
        AppendCategoryRow(root, "Continue Watching Movies", continueRow)
        AppendCategoryRow(root, "All Movies", moviesRow)
    else if filterMode = "SHOWS" then
        AppendCategoryRow(root, "Continue Watching Shows", continueRow)
        AppendCategoryRow(root, "TV Shows & Episodes", showsRow)
    else if filterMode = "MUSIC" then
        AppendCategoryRow(root, "Music & Audio Tracks", musicRow)
    else if filterMode = "GAMES" then
        AppendCategoryRow(root, "Retro Games (Play on TV with Phone QR)", gamesRow)
    else if filterMode = "FAVORITES" then
        AppendCategoryRow(root, "Favorite Live TV Channels", favLive)
        AppendCategoryRow(root, "Favorite Media", favRow)
    end if

    m.mediaRowList.content = root
    hasRows = (m.rowsData.Count() > 0)
    m.mediaRowList.visible = hasRows
    m.emptyStateLabel.visible = (not hasRows)

    if hasRows then
        UpdateHeroFromItem(m.rowsData[0][0])
    else
        m.heroBackdrop.uri = ""
        if filterMode = "LIVE_TV" then
            if query <> "" then
                m.heroTitle.text = "No Live TV channels match """ + m.top.searchQuery + """"
                m.heroMeta.text = "Select Search to clear or update your filter."
                m.emptyStateLabel.text = "No Live TV channels matched your search."
            else
                m.heroTitle.text = "No Live TV channels found on host"
                m.heroMeta.text = "Add an M3U/XMLTV playlist, HDHomeRun tuner, or USB Antenna on your Windows or Linux Host, then press Sync."
                m.emptyStateLabel.text = "Configure Live TV on your Windows or Linux LootStream Host, then press Sync."
            end if
        else if query <> "" then
            m.heroTitle.text = "No results for """ + m.top.searchQuery + """"
            m.heroMeta.text = "Select Search to clear or change your query."
            m.emptyStateLabel.text = "No playable media matched this filter."
        else
            m.heroTitle.text = "Your local library is empty"
            m.heroMeta.text = "Add media folders inside the LootStream PC Host app, then press Sync."
            m.emptyStateLabel.text = "No playable media matched this filter."
        end if
        m.heroOverview.text = ""
    end if
end sub

sub AppendLiveChannelGroups(root as object, channels as object)
    if channels = invalid or channels.Count() = 0 then return

    groupOrder = []
    groupBuckets = {}
    for each ch in channels
        gName = LsAsString(ch.Lookup("groupTitle"))
        if gName = "" then gName = "Live TV"
        gKey = LCase(gName)
        if not groupBuckets.DoesExist(gKey) then
            groupBuckets[gKey] = { label: gName, items: [] }
            groupOrder.Push(gKey)
        end if
        groupBuckets[gKey].items.Push(ch)
    end for

    if groupOrder.Count() <= 1 then
        AppendCategoryRow(root, "All Live TV Channels", channels)
        return
    end if

    maxNamedGroups = 8
    overflowChannels = []
    for i = 0 to groupOrder.Count() - 1
        b = groupBuckets[groupOrder[i]]
        if i < maxNamedGroups then
            AppendCategoryRow(root, "Live TV — " + b.label, b.items)
        else
            for each ch in b.items
                overflowChannels.Push(ch)
            end for
        end if
    end for
    if overflowChannels.Count() > 0 then
        AppendCategoryRow(root, "More Live TV Channels", overflowChannels)
    end if
end sub

function MatchesLiveQuery(ch as object, query as string) as boolean
    if query = "" then return true
    hayParts = [
        LsAsString(ch.Lookup("title")),
        LsAsString(ch.Lookup("channelNumber")),
        LsAsString(ch.Lookup("groupTitle")),
        LsAsString(ch.Lookup("sourceName")),
        LsAsString(ch.Lookup("nowPlayingTitle")),
        LsAsString(ch.Lookup("upcomingText")),
        LsAsString(ch.Lookup("subtitle"))
    ]
    haystack = LCase(LsJoin(hayParts, " "))
    return Instr(1, haystack, query) > 0
end function

function MatchesFilter(it as object, filterMode as string, query as string) as boolean
    mt = it.mediaType
    if filterMode = "LIVE_TV" then return false
    if filterMode = "MOVIES" and mt <> "MOVIE" then return false
    if filterMode = "SHOWS" and mt <> "SERIES" and mt <> "EPISODE" then return false
    if filterMode = "MUSIC" and mt <> "AUDIO" then return false
    if filterMode = "GAMES" and mt <> "GAME" then return false
    if filterMode = "FAVORITES" and it.isFavorite <> true then return false

    if query <> "" then
        haystack = LCase(it.title + " " + it.seriesName + " " + it.genresText + " " + it.castText + " " + it.director + " " + it.subtitle)
        if Instr(1, haystack, query) = 0 then return false
    end if
    return true
end function

sub AppendCategoryRow(root as object, rowTitle as string, items as object)
    if items = invalid or items.Count() = 0 then return
    rowNode = CreateObject("roSGNode", "ContentNode")
    rowNode.title = rowTitle + " (" + items.Count().ToStr() + ")"
    for each it in items
        itemNode = CreateObject("roSGNode", "ContentNode")
        itemNode.title = it.title
        itemNode.addFields({ mediaData: it })
        rowNode.appendChild(itemNode)
    end for
    root.appendChild(rowNode)
    m.rowsData.Push(items)
end sub

function GetFocusedMediaItem() as object
    coord = m.mediaRowList.rowItemFocused
    if coord = invalid or coord.Count() < 2 then return invalid
    rIdx = coord[0]
    cIdx = coord[1]
    if rIdx < 0 or rIdx >= m.rowsData.Count() then return invalid
    rowArr = m.rowsData[rIdx]
    if cIdx < 0 or cIdx >= rowArr.Count() then return invalid
    return rowArr[cIdx]
end function

sub OnRowItemFocused()
    it = GetFocusedMediaItem()
    if it <> invalid then UpdateHeroFromItem(it)
end sub

sub OnRowItemSelected()
    it = GetFocusedMediaItem()
    if it <> invalid then
        m.top.selectedItem = it
    end if
end sub

sub UpdateHeroFromItem(it as object)
    if it = invalid then return

    if it.mediaType = "LIVE_TV" then
        chNum = LsAsString(it.Lookup("channelNumber"))
        if chNum <> "" then
            m.heroTitle.text = "CH " + chNum + "  •  " + it.title
        else
            m.heroTitle.text = it.title
        end if

        liveMeta = ["● LIVE TV"]
        if it.isRecording = true then liveMeta.Push("● RECORDING")
        if it.genresText <> invalid and it.genresText <> "" then liveMeta.Push(it.genresText)
        nowTitle = LsAsString(it.Lookup("nowPlayingTitle"))
        nowTime = LsAsString(it.Lookup("nowPlayingTime"))
        if nowTitle <> "" then
            nowLbl = "NOW: " + nowTitle
            if nowTime <> "" then nowLbl = nowLbl + " (" + nowTime + ")"
            liveMeta.Push(nowLbl)
        end if
        m.heroMeta.text = LsJoin(liveMeta, "   •   ")

        ov = it.overview
        if ov = invalid or ov = "" then ov = "Live TV channel from your local LootStream host."
        m.heroOverview.text = ov
        m.heroHint.text = "OK: Guide & Options   •   PLAY: Watch Live Now   •   UP: Navigation Bar   •   *: Quick Menu"
        m.heroBackdrop.uri = it.posterUrl
        return
    end if

    m.heroHint.text = "OK: Details   •   PLAY: Instant Play   •   UP: Navigation Bar   •   *: Quick Menu"

    titleStr = it.title
    if it.seriesName <> invalid and it.seriesName <> "" and it.episodeBadge <> "" then
        titleStr = it.seriesName + "  •  " + it.episodeBadge + " — " + it.title
    end if
    m.heroTitle.text = titleStr

    metaParts = []
    if it.releaseYear <> invalid and it.releaseYear > 0 then metaParts.Push(it.releaseYear.ToStr())
    if it.contentRating <> invalid and it.contentRating <> "" then metaParts.Push(it.contentRating)
    if it.communityRating <> invalid and it.communityRating <> "" then metaParts.Push("★ " + it.communityRating)
    durStr = LsFormatDurationMs(it.durationMs)
    if durStr <> "" then metaParts.Push(durStr)
    if it.codecBadge <> invalid and it.codecBadge <> "" then metaParts.Push(it.codecBadge)
    if it.hasSubtitles = true then metaParts.Push("CC")
    if it.playbackPositionMs <> invalid and it.playbackPositionMs > 10000 and it.watchStatus <> "WATCHED" then
        metaParts.Push("Resume " + LsFormatClockSec(Int(it.playbackPositionMs / 1000)))
    end if
    m.heroMeta.text = LsJoin(metaParts, "   •   ")

    ov = it.overview
    if ov = invalid or ov = "" then ov = it.genresText
    m.heroOverview.text = ov

    if it.backdropUrl <> invalid and it.backdropUrl <> "" then
        m.heroBackdrop.uri = it.backdropUrl
    else
        m.heroBackdrop.uri = it.posterUrl
    end if
end sub

sub OnToolbarButtonSelected()
    for i = 0 to m.toolbarItems.Count() - 1
        if m.toolbarItems[i].group.hasFocus() then
            m.toolbarIdx = i
            exit for
        end if
    end for

    if m.toolbarIdx = 0 then
        SetFilterAndRefresh("ALL")
    else if m.toolbarIdx = 1 then
        SetFilterAndRefresh("LIVE_TV")
    else if m.toolbarIdx = 2 then
        SetFilterAndRefresh("MOVIES")
    else if m.toolbarIdx = 3 then
        SetFilterAndRefresh("SHOWS")
    else if m.toolbarIdx = 4 then
        SetFilterAndRefresh("MUSIC")
    else if m.toolbarIdx = 5 then
        SetFilterAndRefresh("GAMES")
    else if m.toolbarIdx = 6 then
        SetFilterAndRefresh("FAVORITES")
    else if m.toolbarIdx = 7 then
        if m.top.searchQuery <> "" then
            m.top.requestClearSearch = true
        else
            m.top.requestSearch = true
        end if
    else if m.toolbarIdx = 8 then
        m.top.requestProfilePicker = true
    else if m.toolbarIdx = 9 then
        m.top.requestRefresh = true
    else if m.toolbarIdx = 10 then
        m.top.requestSwitchHost = true
    end if
end sub

function IsToolbarFocused() as boolean
    for each item in m.toolbarItems
        if item.group.hasFocus() then return true
    end for
    return false
end function

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false

    if IsToolbarFocused() then
        if key = "right" then
            if m.toolbarIdx < m.toolbarItems.Count() - 1 then
                m.toolbarIdx = m.toolbarIdx + 1
                m.toolbarItems[m.toolbarIdx].group.setFocus(true)
                UpdateToolbarHighlight()
            end if
            return true
        else if key = "left" then
            if m.toolbarIdx > 0 then
                m.toolbarIdx = m.toolbarIdx - 1
                m.toolbarItems[m.toolbarIdx].group.setFocus(true)
                UpdateToolbarHighlight()
            end if
            return true
        else if key = "OK" then
            OnToolbarButtonSelected()
            return true
        else if key = "down" and m.rowsData.Count() > 0 then
            m.mediaRowList.setFocus(true)
            UpdateToolbarHighlight()
            return true
        end if
    else if m.mediaRowList.hasFocus() then
        if key = "up" then
            coord = m.mediaRowList.rowItemFocused
            if coord = invalid or coord[0] <= 0 then
                m.toolbarItems[m.toolbarIdx].group.setFocus(true)
                UpdateToolbarHighlight()
                return true
            end if
        else if key = "play" then
            it = GetFocusedMediaItem()
            if it <> invalid then
                m.top.playItemDirectly = it
                return true
            end if
        end if
    end if

    return false
end function
