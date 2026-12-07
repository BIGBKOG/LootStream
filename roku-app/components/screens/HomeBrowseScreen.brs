sub Init()
    m.hostInfoLabel = m.top.findNode("hostInfoLabel")
    m.heroBackdrop = m.top.findNode("heroBackdrop")
    m.heroTitle = m.top.findNode("heroTitle")
    m.heroMeta = m.top.findNode("heroMeta")
    m.heroOverview = m.top.findNode("heroOverview")
    m.mediaRowList = m.top.findNode("mediaRowList")
    m.emptyStateLabel = m.top.findNode("emptyStateLabel")

    m.toolbarButtons = [
        m.top.findNode("btnTabAll"),
        m.top.findNode("btnTabMovies"),
        m.top.findNode("btnTabShows"),
        m.top.findNode("btnTabMusic"),
        m.top.findNode("btnTabFavs"),
        m.top.findNode("btnSearch"),
        m.top.findNode("btnProfile"),
        m.top.findNode("btnRefresh"),
        m.top.findNode("btnSwitchHost")
    ]
    m.toolbarIdx = 0

    for i = 0 to m.toolbarButtons.Count() - 1
        m.toolbarButtons[i].observeField("buttonSelected", "OnToolbarButtonSelected")
    end for

    m.mediaRowList.observeField("rowItemFocused", "OnRowItemFocused")
    m.mediaRowList.observeField("rowItemSelected", "OnRowItemSelected")

    m.rowsData = []
    if m.mediaRowList.rowLabelFont <> invalid then m.mediaRowList.rowLabelFont.size = 32
    UpdateToolbarHighlight()
end sub

sub FocusContent()
    if m.rowsData.Count() > 0 then
        m.mediaRowList.setFocus(true)
    else
        m.toolbarButtons[m.toolbarIdx].setFocus(true)
    end if
end sub

sub OnHeaderInfoChanged()
    sName = m.top.serverName
    if sName = "" then sName = "LootStream PC"
    hUrl = m.top.hostUrl
    m.hostInfoLabel.text = "LOCAL LAN  •  " + sName + " (" + hUrl + ")"

    profName = m.top.activeProfileName
    if profName <> "" then
        m.toolbarButtons[6].text = profName
    else
        m.toolbarButtons[6].text = "Profile"
    end if
end sub

sub OnLibraryDataChanged()
    RebuildRows()
end sub

sub SetFilterAndRefresh(filterCode as string)
    m.top.activeFilter = filterCode
    UpdateToolbarHighlight()
    RebuildRows()
end sub

sub UpdateToolbarHighlight()
    f = UCase(m.top.activeFilter)
    tabMap = ["ALL", "MOVIES", "SHOWS", "MUSIC", "FAVORITES"]
    for i = 0 to 4
        btn = m.toolbarButtons[i]
        if tabMap[i] = f then
            btn.textColor = "0x00FF87FF"
        else
            btn.textColor = "0x94A3B8FF"
        end if
    end for
    sq = m.top.searchQuery
    if sq <> invalid and sq.Trim() <> "" then
        m.toolbarButtons[5].text = "Search: " + sq.Trim()
        m.toolbarButtons[5].textColor = "0x00E5FFFF"
    else
        m.toolbarButtons[5].text = "Search"
        m.toolbarButtons[5].textColor = "0xF1F5F9FF"
    end if
end sub

sub RebuildRows()
    items = m.top.allItems
    if items = invalid then items = []

    filterMode = UCase(m.top.activeFilter)
    query = ""
    if m.top.searchQuery <> invalid then query = LCase(m.top.searchQuery.Trim())

    filtered = []
    for each it in items
        if MatchesFilter(it, filterMode, query) then
            filtered.Push(it)
        end if
    end for

    continueRow = []
    moviesRow = []
    showsRow = []
    videosRow = []
    musicRow = []
    favRow = []

    for each it in filtered
        dur = 0
        posMs = 0
        if it.durationMs <> invalid then dur = it.durationMs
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
        AppendCategoryRow(root, "Movies", moviesRow)
        AppendCategoryRow(root, "TV Shows & Episodes", showsRow)
        AppendCategoryRow(root, "Videos", videosRow)
        AppendCategoryRow(root, "Music & Audio", musicRow)
        AppendCategoryRow(root, "Favorites", favRow)
    else if filterMode = "MOVIES" then
        AppendCategoryRow(root, "Continue Watching Movies", continueRow)
        AppendCategoryRow(root, "All Movies", moviesRow)
    else if filterMode = "SHOWS" then
        AppendCategoryRow(root, "Continue Watching Shows", continueRow)
        AppendCategoryRow(root, "TV Shows & Episodes", showsRow)
    else if filterMode = "MUSIC" then
        AppendCategoryRow(root, "Music & Audio Tracks", musicRow)
    else if filterMode = "FAVORITES" then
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
        if query <> "" then
            m.heroTitle.text = "No results for """ + m.top.searchQuery + """"
            m.heroMeta.text = "Select Search to clear or change your query."
        else
            m.heroTitle.text = "Your local library is empty"
            m.heroMeta.text = "Add media folders inside the LootStream PC Host app, then press Sync."
        end if
        m.heroOverview.text = ""
    end if
end sub

function MatchesFilter(it as object, filterMode as string, query as string) as boolean
    mt = it.mediaType
    if filterMode = "MOVIES" and mt <> "MOVIE" then return false
    if filterMode = "SHOWS" and mt <> "SERIES" and mt <> "EPISODE" then return false
    if filterMode = "MUSIC" and mt <> "AUDIO" then return false
    if filterMode = "FAVORITES" and it.isFavorite <> true then return false

    if query <> "" then
        haystack = LCase(it.title + " " + it.seriesName + " " + it.genresText + " " + it.castText + " " + it.director + " " + it.subtitle)
        if Instr(1, haystack, query) = 0 then return false
    end if
    return true
end function

sub AppendCategoryRow(root as object, rowTitle as string, items as object)
    if items.Count() = 0 then return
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
    for i = 0 to m.toolbarButtons.Count() - 1
        if m.toolbarButtons[i].hasFocus() then
            m.toolbarIdx = i
            exit for
        end if
    end for

    if m.toolbarIdx = 0 then
        SetFilterAndRefresh("ALL")
    else if m.toolbarIdx = 1 then
        SetFilterAndRefresh("MOVIES")
    else if m.toolbarIdx = 2 then
        SetFilterAndRefresh("SHOWS")
    else if m.toolbarIdx = 3 then
        SetFilterAndRefresh("MUSIC")
    else if m.toolbarIdx = 4 then
        SetFilterAndRefresh("FAVORITES")
    else if m.toolbarIdx = 5 then
        if m.top.searchQuery <> "" then
            m.top.requestClearSearch = true
        else
            m.top.requestSearch = true
        end if
    else if m.toolbarIdx = 6 then
        m.top.requestProfilePicker = true
    else if m.toolbarIdx = 7 then
        m.top.requestRefresh = true
    else if m.toolbarIdx = 8 then
        m.top.requestSwitchHost = true
    end if
end sub

function IsToolbarFocused() as boolean
    for each b in m.toolbarButtons
        if b.hasFocus() then return true
    end for
    return false
end function

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false

    if IsToolbarFocused() then
        if key = "right" then
            if m.toolbarIdx < m.toolbarButtons.Count() - 1 then
                m.toolbarIdx = m.toolbarIdx + 1
                m.toolbarButtons[m.toolbarIdx].setFocus(true)
            end if
            return true
        else if key = "left" then
            if m.toolbarIdx > 0 then
                m.toolbarIdx = m.toolbarIdx - 1
                m.toolbarButtons[m.toolbarIdx].setFocus(true)
            end if
            return true
        else if key = "down" and m.rowsData.Count() > 0 then
            m.mediaRowList.setFocus(true)
            return true
        end if
    else if m.mediaRowList.hasFocus() then
        if key = "up" then
            coord = m.mediaRowList.rowItemFocused
            if coord = invalid or coord[0] <= 0 then
                m.toolbarButtons[m.toolbarIdx].setFocus(true)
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
