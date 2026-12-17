sub Init()
    m.top.backgroundURI = ""
    m.top.backgroundColor = "0x0C1429FF"

    m.connectScreen = m.top.findNode("connectScreen")
    m.homeScreen = m.top.findNode("homeScreen")
    m.detailOverlay = m.top.findNode("detailOverlay")
    m.playerScreen = m.top.findNode("playerScreen")
    m.gameScreen = m.top.findNode("gameScreen")

    ' ConnectScreen observers
    m.connectScreen.observeField("requestScan", "OnConnectRequestScan")
    m.connectScreen.observeField("requestManualIp", "OnConnectRequestManualIp")
    m.connectScreen.observeField("requestQuickCode", "OnConnectRequestQuickCode")
    m.connectScreen.observeField("selectedHost", "OnConnectHostSelected")

    ' HomeBrowseScreen observers
    m.homeScreen.observeField("selectedItem", "OnHomeItemSelected")
    m.homeScreen.observeField("playItemDirectly", "OnHomePlayDirectly")
    m.homeScreen.observeField("requestSearch", "OnHomeRequestSearch")
    m.homeScreen.observeField("requestClearSearch", "OnHomeClearSearch")
    m.homeScreen.observeField("requestRefresh", "OnHomeRequestRefresh")
    m.homeScreen.observeField("requestProfilePicker", "OnHomeRequestProfilePicker")
    m.homeScreen.observeField("requestSwitchHost", "OnHomeRequestSwitchHost")

    ' MediaDetailOverlay observers
    m.detailOverlay.observeField("requestPlay", "OnDetailRequestPlay")
    m.detailOverlay.observeField("requestToggleFavorite", "OnDetailToggleFavorite")
    m.detailOverlay.observeField("requestToggleWatched", "OnDetailToggleWatched")
    m.detailOverlay.observeField("requestClose", "OnDetailClose")

    ' PlayerScreen observers
    m.playerScreen.observeField("progressSaved", "OnPlayerProgressSaved")
    m.playerScreen.observeField("playbackClosed", "OnPlayerClosed")

    ' GameScreen observers
    m.gameScreen.observeField("gameClosed", "OnGameClosed")

    m.activeHostUrl = ""
    m.activeToken = ""
    m.activeServerName = ""
    m.activeProfileId = ""
    m.activeProfileName = "Default"
    m.profiles = []
    m.allItems = []
    m.liveChannels = []
    m.dvrRecordings = []
    m.pendingPairHostUrl = ""
    m.pendingPairMode = "" ' "MANUAL_IP", "QUICK_CODE", "PIN_OR_CODE"
    m.activeDialogMode = ""

    saved = LsLoadSavedHostConfig()
    if saved <> invalid and saved.token <> "" then
        m.activeHostUrl = saved.url
        m.activeToken = saved.token
        m.activeServerName = saved.serverName
        ShowHomeScreen()
        FetchLibrary()
    else
        ShowConnectScreen()
        StartHostDiscovery()
    end if
end sub

' ==================== SCREEN TRANSITIONS ====================

sub ShowConnectScreen()
    m.homeScreen.visible = false
    m.detailOverlay.visible = false
    m.playerScreen.visible = false
    m.gameScreen.visible = false
    m.connectScreen.visible = true
    m.connectScreen.callFunc("FocusDefault")
end sub

sub ShowHomeScreen()
    m.connectScreen.visible = false
    m.detailOverlay.visible = false
    m.playerScreen.visible = false
    m.gameScreen.visible = false
    m.homeScreen.visible = true
    m.homeScreen.serverName = m.activeServerName
    m.homeScreen.hostUrl = m.activeHostUrl
    m.homeScreen.activeProfileName = m.activeProfileName
    m.homeScreen.callFunc("FocusContent")
end sub

' ==================== HOST DISCOVERY & PAIRING ====================

sub StartHostDiscovery()
    m.connectScreen.isScanning = true
    m.connectScreen.statusIsError = false
    m.connectScreen.statusMessage = "Scanning local Wi-Fi / LAN (UDP :8766) for LootStream PC hosts..."

    t = CreateObject("roSGNode", "DiscoverHostsTask")
    t.savedHostUrl = m.activeHostUrl
    t.observeField("result", "OnDiscoveryFinished")
    t.control = "RUN"
    m.discoverTask = t
end sub

sub OnDiscoveryFinished()
    m.connectScreen.isScanning = false
    res = m.discoverTask.result
    if res = invalid then
        m.connectScreen.statusIsError = true
        m.connectScreen.statusMessage = "Local scan finished with no response."
        return
    end if

    hosts = res.hosts
    if hosts = invalid then hosts = []
    m.connectScreen.hosts = hosts
    if hosts.Count() > 0 then
        m.connectScreen.statusIsError = false
        m.connectScreen.statusMessage = "Found " + hosts.Count().ToStr() + " local LootStream host(s). Select a host to connect."
    else
        m.connectScreen.statusIsError = false
        m.connectScreen.statusMessage = "No local hosts found automatically. Choose 'Enter Local IP Address' to pair manually."
    end if
end sub

sub OnConnectRequestScan()
    StartHostDiscovery()
end sub

sub OnConnectRequestManualIp()
    prefix = LsGetLocalSubnetPrefix()
    if prefix = "" then prefix = "192.168.1."

    dlg = CreateObject("roSGNode", "KeyboardDialog")
    dlg.title = "Enter Local PC Host IP"
    dlg.message = ["Local Wi-Fi / LAN only (e.g. 192.168.1.50:8765). Tailscale or remote URLs are blocked."]
    dlg.text = prefix
    dlg.buttons = ["Connect", "Cancel"]
    dlg.observeField("buttonSelected", "OnDialogButtonSelected")
    m.activeDialogMode = "MANUAL_IP"
    m.top.dialog = dlg
end sub

sub OnConnectRequestQuickCode()
    hosts = m.connectScreen.hosts
    targetUrl = m.activeHostUrl
    if (targetUrl = "" or targetUrl = invalid) and hosts <> invalid and hosts.Count() > 0 then
        targetUrl = hosts[0].url
    end if

    if targetUrl = "" or targetUrl = invalid then
        ShowInfoDialog("Local IP Needed First", "No local host was found automatically. Enter your PC's local Wi-Fi IP first, then enter your 6-digit code.")
        return
    end if

    PromptSixDigitCode(targetUrl)
end sub

sub OnConnectHostSelected()
    h = m.connectScreen.selectedHost
    if h = invalid then return
    if h.requiresPin = true then
        PromptPinOrQuickCode(h.url, h.serverName)
    else
        StartPairing(h.url, "", "", false)
    end if
end sub

sub PromptSixDigitCode(hostUrl as string)
    m.pendingPairHostUrl = hostUrl
    dlg = CreateObject("roSGNode", "PinDialog")
    dlg.title = "6-Digit Easy Connect"
    dlg.message = "Enter the 6-digit code shown on your local LootStream Host (" + hostUrl + ")."
    dlg.numPinEntryFields = 6
    dlg.buttons = ["Connect", "Cancel"]
    dlg.observeField("buttonSelected", "OnDialogButtonSelected")
    m.activeDialogMode = "QUICK_CODE"
    m.top.dialog = dlg
end sub

sub PromptPinOrQuickCode(hostUrl as string, serverName as string)
    m.pendingPairHostUrl = hostUrl
    dlg = CreateObject("roSGNode", "KeyboardDialog")
    dlg.title = "Pair with " + serverName
    dlg.message = ["Enter the 6-digit Easy Connect code OR your Host Pairing PIN for " + hostUrl + "."]
    dlg.buttons = ["Pair", "Cancel"]
    dlg.observeField("buttonSelected", "OnDialogButtonSelected")
    m.activeDialogMode = "PIN_OR_CODE"
    m.top.dialog = dlg
end sub

sub StartPairing(hostUrl as string, quickCode as string, pin as string, probeOnly as boolean)
    validated = LsValidateLocalHostUrl(hostUrl, 8765)
    if not validated.ok then
        m.connectScreen.statusIsError = true
        m.connectScreen.statusMessage = validated.error
        ShowInfoDialog("Local Hosting Only", validated.error)
        return
    end if

    m.connectScreen.statusIsError = false
    if probeOnly then
        m.connectScreen.statusMessage = "Checking local host " + validated.url + "..."
    else
        m.connectScreen.statusMessage = "Pairing with " + validated.url + "..."
    end if

    t = CreateObject("roSGNode", "PairHostTask")
    t.hostUrl = validated.url
    t.quickCode = quickCode
    t.pin = pin
    t.probeOnly = probeOnly
    t.observeField("result", "OnPairTaskFinished")
    t.control = "RUN"
    m.pairTask = t
end sub

sub OnPairTaskFinished()
    res = m.pairTask.result
    if res = invalid or res.ok <> true then
        errMsg = "Could not connect to local host."
        if res <> invalid and res.error <> invalid and res.error <> "" then errMsg = res.error
        m.connectScreen.statusIsError = true
        m.connectScreen.statusMessage = errMsg
        ShowInfoDialog("Connection Failed", errMsg)
        return
    end if

    if res.probeOnly = true then
        h = res.host
        if h.requiresPin = true then
            PromptPinOrQuickCode(h.url, h.serverName)
        else
            StartPairing(h.url, "", "", false)
        end if
        return
    end if

    m.activeHostUrl = res.hostUrl
    m.activeToken = res.token
    m.activeServerName = res.serverName
    m.connectScreen.statusIsError = false
    m.connectScreen.statusMessage = "Connected to " + res.serverName
    ShowHomeScreen()
    FetchLibrary()
end sub

' ==================== LIBRARY & PROFILES ====================

sub FetchLibrary()
    if m.activeHostUrl = "" or m.activeToken = "" then
        ShowConnectScreen()
        return
    end if

    t = CreateObject("roSGNode", "FetchLibraryTask")
    t.hostUrl = m.activeHostUrl
    t.token = m.activeToken
    t.observeField("result", "OnLibraryFetched")
    t.control = "RUN"
    m.fetchTask = t
end sub

sub OnLibraryFetched()
    res = m.fetchTask.result
    if res = invalid or res.ok <> true then
        errMsg = "Unable to load local library."
        if res <> invalid and res.error <> invalid and res.error <> "" then errMsg = res.error
        if res <> invalid and res.unauthorized = true then
            LsClearSavedHostConfig()
            m.activeToken = ""
            m.connectScreen.statusIsError = true
            m.connectScreen.statusMessage = "Session expired or host token reset. Please pair again."
            ShowConnectScreen()
            StartHostDiscovery()
        else
            m.connectScreen.statusIsError = true
            m.connectScreen.statusMessage = "Host unreachable (" + errMsg + "). Check Wi-Fi and LootStream PC Host."
            ShowConnectScreen()
            StartHostDiscovery()
        end if
        return
    end if

    if res.hostUrl <> invalid and res.hostUrl <> "" and res.hostUrl <> m.activeHostUrl then
        m.activeHostUrl = res.hostUrl
    end if
    m.profiles = res.profiles
    m.activeProfileId = res.activeProfileId
    m.activeProfileName = res.activeProfileName
    m.activeServerName = res.serverName
    m.allItems = res.items
    m.liveChannels = res.Lookup("liveChannels")
    if m.liveChannels = invalid then m.liveChannels = []
    m.dvrRecordings = res.Lookup("dvrRecordings")
    if m.dvrRecordings = invalid then m.dvrRecordings = []
    activeDvrCount = LsToInt(res.Lookup("activeDvrCount"), 0)

    m.homeScreen.serverName = m.activeServerName
    m.homeScreen.hostUrl = m.activeHostUrl
    m.homeScreen.activeProfileName = m.activeProfileName
    m.homeScreen.allItems = m.allItems
    m.homeScreen.liveChannels = m.liveChannels
    m.homeScreen.dvrRecordings = m.dvrRecordings
    m.homeScreen.activeDvrCount = activeDvrCount
    m.homeScreen.callFunc("FocusContent")
end sub

sub OnHomeItemSelected()
    it = m.homeScreen.selectedItem
    if it = invalid then return
    m.detailOverlay.item = it
    m.detailOverlay.visible = true
    m.detailOverlay.callFunc("FocusButtons")
end sub

sub OnHomePlayDirectly()
    it = m.homeScreen.playItemDirectly
    if it = invalid then return
    LaunchPlayer({ item: it, fromBeginning: false })
end sub

sub OnHomeRequestSearch()
    dlg = CreateObject("roSGNode", "KeyboardDialog")
    dlg.title = "Search Local Library"
    dlg.message = ["Filter movies, TV shows, music, cast, or genres:"]
    dlg.text = m.homeScreen.searchQuery
    dlg.buttons = ["Search", "Clear", "Cancel"]
    dlg.observeField("buttonSelected", "OnDialogButtonSelected")
    m.activeDialogMode = "SEARCH"
    m.top.dialog = dlg
end sub

sub OnHomeClearSearch()
    m.homeScreen.searchQuery = ""
    m.homeScreen.callFunc("UpdateToolbarHighlight")
    m.homeScreen.callFunc("RebuildRows")
end sub

sub OnHomeRequestRefresh()
    FetchLibrary()
end sub

sub OnHomeRequestProfilePicker()
    if m.profiles = invalid or m.profiles.Count() = 0 then
        ShowInfoDialog("Profiles", "No extra host profiles configured on " + m.activeServerName + ".")
        return
    end if

    btns = []
    for each p in m.profiles
        lbl = p.name
        if p.maxRating <> invalid and p.maxRating <> "" then lbl = lbl + " (" + p.maxRating + ")"
        if p.id = m.activeProfileId then lbl = "✓ " + lbl
        btns.Push(lbl)
    end for
    btns.Push("Cancel")

    dlg = CreateObject("roSGNode", "Dialog")
    dlg.title = "Select Host Profile"
    dlg.message = "Switching profiles filters content ratings on your local TV view."
    dlg.buttons = btns
    dlg.observeField("buttonSelected", "OnDialogButtonSelected")
    m.activeDialogMode = "PROFILE_PICKER"
    m.top.dialog = dlg
end sub

sub OnHomeRequestSwitchHost()
    dlg = CreateObject("roSGNode", "Dialog")
    dlg.title = "Local Host Connection"
    dlg.message = "Connected to " + m.activeServerName + " (" + m.activeHostUrl + ")."
    dlg.buttons = ["Switch Local Host", "Forget Saved Host", "Cancel"]
    dlg.observeField("buttonSelected", "OnDialogButtonSelected")
    m.activeDialogMode = "SWITCH_HOST"
    m.top.dialog = dlg
end sub

' ==================== DETAIL & PLAYBACK ====================

sub OnDetailRequestPlay()
    req = m.detailOverlay.requestPlay
    if req = invalid then return
    LaunchPlayer(req)
end sub

sub LaunchPlayer(req as object)
    if req <> invalid and req.item <> invalid and req.item.mediaType = "GAME" then
        LaunchGameScreen(req.item)
        return
    end if
    m.playerScreen.hostUrl = m.activeHostUrl
    m.playerScreen.token = m.activeToken
    m.playerScreen.profileId = m.activeProfileId
    m.playerScreen.profileName = m.activeProfileName
    m.playerScreen.liveChannels = m.liveChannels
    m.playerScreen.visible = true
    m.playerScreen.playRequest = req
end sub

sub LaunchGameScreen(it as object)
    m.gameScreen.hostUrl = m.activeHostUrl
    m.gameScreen.token = m.activeToken
    m.gameScreen.visible = true
    m.gameScreen.gameItem = it
end sub

sub OnDetailToggleFavorite()
    it = m.detailOverlay.requestToggleFavorite
    if it = invalid then return
    nextFav = not (it.isFavorite = true)

    t = CreateObject("roSGNode", "SyncProgressTask")
    t.hostUrl = m.activeHostUrl
    t.token = m.activeToken
    t.itemId = it.id
    if it.mediaType = "LIVE_TV" then
        t.action = "iptv_favorite"
    else
        t.action = "favorite"
    end if
    t.isFavorite = nextFav
    t.control = "RUN"
    m.favSyncTask = t

    if it.mediaType = "LIVE_TV" then
        UpdateLocalLiveChannelField(it.id, { isFavorite: nextFav })
    else
        UpdateLocalItemField(it.id, { isFavorite: nextFav })
    end if
    it.isFavorite = nextFav
    m.detailOverlay.item = it
end sub

sub OnDetailToggleWatched()
    it = m.detailOverlay.requestToggleWatched
    if it = invalid then return
    nextStatus = "WATCHED"
    if it.watchStatus = "WATCHED" then nextStatus = "UNWATCHED"

    t = CreateObject("roSGNode", "SyncProgressTask")
    t.hostUrl = m.activeHostUrl
    t.token = m.activeToken
    t.itemId = it.id
    t.action = "watched"
    t.watchStatus = nextStatus
    t.control = "RUN"
    m.watchedSyncTask = t

    UpdateLocalItemField(it.id, { watchStatus: nextStatus })
    it.watchStatus = nextStatus
    m.detailOverlay.item = it
end sub

sub OnDetailClose()
    m.detailOverlay.visible = false
    m.homeScreen.callFunc("FocusContent")
end sub

sub OnPlayerProgressSaved()
    info = m.playerScreen.progressSaved
    if info = invalid then return
    if info.Lookup("error") <> invalid and info.error <> "" then
        ShowInfoDialog("Playback Error", info.error)
        return
    end if

    if info.Lookup("itemId") <> invalid then
        UpdateLocalItemField(info.itemId, {
            playbackPositionMs: info.positionMs,
            durationMs: info.durationMs,
            watchStatus: info.watchStatus
        })
        if m.detailOverlay.visible and m.detailOverlay.item <> invalid and m.detailOverlay.item.id = info.itemId then
            updated = FindItemById(info.itemId)
            if updated <> invalid then m.detailOverlay.item = updated
        end if
    end if
end sub

sub OnPlayerClosed()
    m.playerScreen.visible = false
    if m.detailOverlay.visible then
        m.detailOverlay.callFunc("FocusButtons")
    else
        m.homeScreen.callFunc("FocusContent")
    end if
end sub

sub OnGameClosed()
    m.gameScreen.visible = false
    if m.detailOverlay.visible then
        m.detailOverlay.callFunc("FocusButtons")
    else
        m.homeScreen.callFunc("FocusContent")
    end if
end sub

sub UpdateLocalItemField(itemId as string, updates as object)
    if m.allItems = invalid then return
    for i = 0 to m.allItems.Count() - 1
        it = m.allItems[i]
        if it.id = itemId then
            for each k in updates
                it[k] = updates[k]
            end for
            m.allItems[i] = it
            exit for
        end if
    end for
    m.homeScreen.allItems = m.allItems
end sub

sub UpdateLocalLiveChannelField(channelId as string, updates as object)
    if m.liveChannels = invalid then return
    for i = 0 to m.liveChannels.Count() - 1
        ch = m.liveChannels[i]
        if ch.id = channelId then
            for each k in updates
                ch[k] = updates[k]
            end for
            m.liveChannels[i] = ch
            exit for
        end if
    end for
    m.homeScreen.liveChannels = m.liveChannels
end sub

function FindItemById(itemId as string) as object
    if m.allItems = invalid then return invalid
    for each it in m.allItems
        if it.id = itemId then return it
    end for
    return invalid
end function

' ==================== DIALOG HANDLERS ====================

sub ShowInfoDialog(title as string, msg as string)
    dlg = CreateObject("roSGNode", "Dialog")
    dlg.title = title
    dlg.message = msg
    dlg.buttons = ["OK"]
    dlg.observeField("buttonSelected", "OnDialogButtonSelected")
    m.activeDialogMode = "INFO"
    m.top.dialog = dlg
end sub

sub OpenQuickMenuDialog()
    dlg = CreateObject("roSGNode", "Dialog")
    dlg.title = "LootStream Local Menu"
    dlg.message = "Connected to " + m.activeServerName
    dlg.buttons = ["Live TV", "Search Library", "Switch Profile", "Sync Library", "Switch Host", "Close"]
    dlg.observeField("buttonSelected", "OnDialogButtonSelected")
    m.activeDialogMode = "QUICK_MENU"
    m.top.dialog = dlg
end sub

sub OnDialogButtonSelected()
    dlg = m.top.dialog
    if dlg = invalid then return
    idx = dlg.buttonSelected
    mode = m.activeDialogMode
    textVal = ""
    if dlg.hasField("text") and dlg.text <> invalid then textVal = dlg.text.Trim()
    pinVal = ""
    if dlg.hasField("pin") and dlg.pin <> invalid then pinVal = dlg.pin.Trim()

    m.top.dialog = invalid
    m.activeDialogMode = ""

    if mode = "MANUAL_IP" then
        if idx = 0 then
            StartPairing(textVal, "", "", true)
        else
            m.connectScreen.callFunc("FocusDefault")
        end if
    else if mode = "QUICK_CODE" then
        if idx = 0 and pinVal <> "" then
            StartPairing(m.pendingPairHostUrl, pinVal, "", false)
        else
            m.connectScreen.callFunc("FocusDefault")
        end if
    else if mode = "PIN_OR_CODE" then
        if idx = 0 and textVal <> "" then
            if Len(textVal) = 6 and LsIsDigitsOnly(textVal) then
                StartPairing(m.pendingPairHostUrl, textVal, "", false)
            else
                StartPairing(m.pendingPairHostUrl, "", textVal, false)
            end if
        else
            m.connectScreen.callFunc("FocusDefault")
        end if
    else if mode = "SEARCH" then
        if idx = 0 then
            m.homeScreen.searchQuery = textVal
            m.homeScreen.callFunc("UpdateToolbarHighlight")
            m.homeScreen.callFunc("RebuildRows")
        else if idx = 1 then
            OnHomeClearSearch()
        end if
        m.homeScreen.callFunc("FocusContent")
    else if mode = "PROFILE_PICKER" then
        if idx >= 0 and idx < m.profiles.Count() then
            chosen = m.profiles[idx]
            pt = CreateObject("roSGNode", "ProfileTask")
            pt.hostUrl = m.activeHostUrl
            pt.token = m.activeToken
            pt.profileId = chosen.id
            pt.observeField("result", "OnProfileSwitched")
            pt.control = "RUN"
            m.profileTask = pt
        else
            m.homeScreen.callFunc("FocusContent")
        end if
    else if mode = "SWITCH_HOST" then
        if idx = 0 then
            ShowConnectScreen()
            StartHostDiscovery()
        else if idx = 1 then
            LsClearSavedHostConfig()
            m.activeHostUrl = ""
            m.activeToken = ""
            m.activeServerName = ""
            m.allItems = []
            m.liveChannels = []
            m.dvrRecordings = []
            ShowConnectScreen()
            StartHostDiscovery()
        else
            m.homeScreen.callFunc("FocusContent")
        end if
    else if mode = "QUICK_MENU" then
        if idx = 0 then
            m.homeScreen.callFunc("SelectLiveTvTab")
        else if idx = 1 then
            OnHomeRequestSearch()
        else if idx = 2 then
            OnHomeRequestProfilePicker()
        else if idx = 3 then
            FetchLibrary()
        else if idx = 4 then
            OnHomeRequestSwitchHost()
        else
            m.homeScreen.callFunc("FocusContent")
        end if
    else
        if m.connectScreen.visible then
            m.connectScreen.callFunc("FocusDefault")
        else if m.homeScreen.visible then
            m.homeScreen.callFunc("FocusContent")
        end if
    end if
end sub

sub OnProfileSwitched()
    FetchLibrary()
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if m.homeScreen.visible and not m.detailOverlay.visible and not m.playerScreen.visible and not m.gameScreen.visible then
        if key = "options" then
            OpenQuickMenuDialog()
            return true
        end if
    end if
    return false
end function
