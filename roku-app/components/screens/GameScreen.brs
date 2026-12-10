sub Init()
    m.sysBadgeBg = m.top.findNode("sysBadgeBg")
    m.sysBadgeLabel = m.top.findNode("sysBadgeLabel")
    m.gameTitleLabel = m.top.findNode("gameTitleLabel")
    m.engineStatusLabel = m.top.findNode("engineStatusLabel")

    m.stageGroup = m.top.findNode("stageGroup")
    m.stageBorder = m.top.findNode("stageBorder")
    m.stageInner = m.top.findNode("stageInner")
    m.framePosterA = m.top.findNode("framePosterA")
    m.framePosterB = m.top.findNode("framePosterB")
    m.stageLoadingLabel = m.top.findNode("stageLoadingLabel")

    m.qrPanel = m.top.findNode("qrPanel")
    m.qrPoster = m.top.findNode("qrPoster")
    m.phoneStatusBg = m.top.findNode("phoneStatusBg")
    m.phoneStatusLabel = m.top.findNode("phoneStatusLabel")
    m.gamepadUrlLabel = m.top.findNode("gamepadUrlLabel")
    m.syncStatusLabel = m.top.findNode("syncStatusLabel")

    m.frameTimer = m.top.findNode("frameTimer")
    m.statusTimer = m.top.findNode("statusTimer")

    m.hudIds = ["btnToggleQr", "btnSaveNow", "btnExitGame"]
    m.hudItems = []
    for each hid in m.hudIds
        m.hudItems.Push({
            group: m.top.findNode(hid),
            focusRing: m.top.findNode(hid + "Focus"),
            bg: m.top.findNode(hid + "Bg"),
            lbl: m.top.findNode(hid + "Lbl")
        })
    end for
    m.hudIdx = 0

    m.framePosterA.observeField("loadStatus", "OnFrameALoadStatus")
    m.framePosterB.observeField("loadStatus", "OnFrameBLoadStatus")
    m.frameTimer.observeField("fire", "OnFrameTimerFire")
    m.statusTimer.observeField("fire", "OnStatusTimerFire")

    m.sessionId = ""
    m.frameBaseUrl = ""
    m.frameSeq = 0
    m.usePosterA = true
    m.frameInFlight = false
    m.stuckTicks = 0
    m.qrVisible = true
    m.activeBackend = ""
    m.isClosing = false
end sub

sub OnGameItemSet()
    it = m.top.gameItem
    if it = invalid then return

    m.isClosing = false
    m.sessionId = ""
    m.frameBaseUrl = ""
    m.frameSeq = 0
    m.frameInFlight = false
    m.stuckTicks = 0
    m.qrVisible = true
    m.hudIdx = 0

    sysCode = "nes"
    if it.romSystem <> invalid and it.romSystem <> "" then sysCode = LCase(it.romSystem)
    if sysCode = "snes" then
        m.sysBadgeBg.color = "0x6D28D9FF"
        m.sysBadgeLabel.text = "SNES"
    else
        m.sysBadgeBg.color = "0xDC2626FF"
        m.sysBadgeLabel.text = "NES"
    end if

    m.gameTitleLabel.text = it.title
    m.engineStatusLabel.text = "Starting TV arcade session & loading synced saves..."
    m.stageLoadingLabel.text = "Starting TV Game Session..."
    m.stageLoadingLabel.visible = true
    m.framePosterA.visible = false
    m.framePosterB.visible = false
    m.framePosterA.uri = ""
    m.framePosterB.uri = ""
    m.qrPoster.uri = ""
    m.gamepadUrlLabel.text = ""
    m.phoneStatusLabel.text = "Waiting for phone QR scan..."
    m.phoneStatusLabel.color = "0xFBBF24FF"
    m.syncStatusLabel.text = "Loading synced saves from host cache..."

    ApplyQrLayout()
    m.hudItems[0].group.setFocus(true)
    UpdateHudHighlight()

    t = CreateObject("roSGNode", "GameSessionTask")
    t.hostUrl = m.top.hostUrl
    t.token = m.top.token
    t.action = "start"
    t.itemId = it.id
    t.observeField("result", "OnSessionTaskResult")
    t.control = "RUN"
    m.startTask = t
end sub

sub OnSessionTaskResult()
    if m.startTask = invalid then return
    res = m.startTask.result
    if res = invalid or res.ok <> true then
        errTxt = "Could not start TV game session."
        if res <> invalid and res.error <> invalid and res.error <> "" then errTxt = res.error
        m.engineStatusLabel.text = errTxt
        m.stageLoadingLabel.text = errTxt
        m.stageLoadingLabel.visible = true
        return
    end if

    m.sessionId = LsAsString(res.sessionId)
    m.activeBackend = LsAsString(res.backend)
    qrRel = LsAsString(res.qrPngUrl)
    frameRel = LsAsString(res.frameUrl)
    gpUrl = LsAsString(res.gamepadUrl)
    noteTxt = LsAsString(res.note)

    if qrRel <> "" then
        m.qrPoster.uri = LsBuildAuthedUrl(m.top.hostUrl, qrRel, m.top.token)
    end if
    m.gamepadUrlLabel.text = gpUrl
    m.frameBaseUrl = LsBuildAuthedUrl(m.top.hostUrl, frameRel, "")

    if Left(m.activeBackend, 9) = "libretro:" then
        m.engineStatusLabel.text = "Live TV Video (" + m.activeBackend + ")  •  Phone QR Active"
        m.syncStatusLabel.text = "Auto-save & SRAM synced! Saves sync automatically every 25s & on exit."
    else
        m.engineStatusLabel.text = "Phone Controller Companion  •  " + noteTxt
        m.syncStatusLabel.text = "Install RetroArch + libretro NES/SNES core on host PC for full live video."
    end if

    m.frameTimer.control = "start"
    m.statusTimer.control = "start"
    RequestNextFrame()
end sub

sub ApplyQrLayout()
    m.qrPanel.visible = m.qrVisible
    if m.qrVisible then
        m.stageGroup.translation = [60, 118]
        m.stageBorder.width = 1200
        m.stageBorder.height = 900
        m.stageInner.width = 1192
        m.stageInner.height = 892
        m.framePosterA.width = 1192
        m.framePosterA.height = 892
        m.framePosterB.width = 1192
        m.framePosterB.height = 892
        m.stageLoadingLabel.width = 1112
        m.stageLoadingLabel.translation = [40, 410]
        m.hudItems[0].lbl.text = "Hide Phone QR"
    else
        m.stageGroup.translation = [312, 110]
        m.stageBorder.width = 1296
        m.stageBorder.height = 930
        m.stageInner.width = 1288
        m.stageInner.height = 922
        m.framePosterA.width = 1288
        m.framePosterA.height = 922
        m.framePosterB.width = 1288
        m.framePosterB.height = 922
        m.stageLoadingLabel.width = 1208
        m.stageLoadingLabel.translation = [40, 420]
        m.hudItems[0].lbl.text = "Show Phone QR"
    end if
end sub

sub UpdateHudHighlight()
    for i = 0 to m.hudItems.Count() - 1
        item = m.hudItems[i]
        isFocused = item.group.hasFocus()
        if isFocused then
            item.focusRing.opacity = 1.0
            item.bg.color = "0x00E5FFFF"
            item.lbl.color = "0x070B16FF"
        else
            item.focusRing.opacity = 0.0
            if i = 0 then
                item.bg.color = "0x14203CFF"
                item.lbl.color = "0x00E5FFFF"
            else if i = 1 then
                item.bg.color = "0x14203CFF"
                item.lbl.color = "0x00FF87FF"
            else
                item.bg.color = "0x3B1224FF"
                item.lbl.color = "0xFCA5A5FF"
            end if
        end if
    end for
end sub

sub OnFrameTimerFire()
    if m.isClosing or m.frameBaseUrl = "" then return
    if m.frameInFlight then
        m.stuckTicks = m.stuckTicks + 1
        if m.stuckTicks >= 12 then
            m.frameInFlight = false
            m.stuckTicks = 0
        else
            return
        end if
    end if
    RequestNextFrame()
end sub

sub RequestNextFrame()
    if m.frameBaseUrl = "" or m.isClosing then return
    m.frameSeq = m.frameSeq + 1
    sep = "?"
    if Instr(1, m.frameBaseUrl, "?") > 0 then sep = "&"
    frameUri = m.frameBaseUrl + sep + "seq=" + m.frameSeq.ToStr()
    m.frameInFlight = true
    m.stuckTicks = 0
    m.usePosterA = not m.usePosterA
    if m.usePosterA then
        m.framePosterA.uri = frameUri
    else
        m.framePosterB.uri = frameUri
    end if
end sub

sub OnFrameALoadStatus()
    ls = m.framePosterA.loadStatus
    if ls = "ready" then
        m.framePosterA.visible = true
        m.framePosterB.visible = false
        m.stageLoadingLabel.visible = false
        m.frameInFlight = false
        m.stuckTicks = 0
    else if ls = "failed" then
        m.frameInFlight = false
        m.stuckTicks = 0
    end if
end sub

sub OnFrameBLoadStatus()
    ls = m.framePosterB.loadStatus
    if ls = "ready" then
        m.framePosterB.visible = true
        m.framePosterA.visible = false
        m.stageLoadingLabel.visible = false
        m.frameInFlight = false
        m.stuckTicks = 0
    else if ls = "failed" then
        m.frameInFlight = false
        m.stuckTicks = 0
    end if
end sub

sub OnStatusTimerFire()
    if m.isClosing or m.sessionId = "" then return
    t = CreateObject("roSGNode", "GameSessionTask")
    t.hostUrl = m.top.hostUrl
    t.token = m.top.token
    t.action = "poll"
    t.sessionId = m.sessionId
    t.observeField("result", "OnPollResult")
    t.control = "RUN"
    m.pollTask = t
end sub

sub OnPollResult()
    if m.pollTask = invalid then return
    res = m.pollTask.result
    if res = invalid or res.ok <> true then return
    cnt = LsToInt(res.clients, 0)
    if cnt > 0 then
        m.phoneStatusLabel.text = cnt.ToStr() + " Phone Connected"
        m.phoneStatusLabel.color = "0x00FF87FF"
    else
        m.phoneStatusLabel.text = "Waiting for phone QR scan..."
        m.phoneStatusLabel.color = "0xFBBF24FF"
    end if
    lastSave = 0
    if res.lastSaveAt <> invalid then lastSave = res.lastSaveAt
    if lastSave > 0 then
        m.syncStatusLabel.text = "Progress synced to PC host & shared across Android devices."
    end if
end sub

sub TriggerSaveNow()
    if m.sessionId = "" then return
    m.syncStatusLabel.text = "Syncing save state & SRAM to host..."
    t = CreateObject("roSGNode", "GameSessionTask")
    t.hostUrl = m.top.hostUrl
    t.token = m.top.token
    t.action = "save"
    t.sessionId = m.sessionId
    t.observeField("result", "OnSaveTaskResult")
    t.control = "RUN"
    m.saveTask = t
end sub

sub OnSaveTaskResult()
    if m.saveTask = invalid then return
    res = m.saveTask.result
    if res <> invalid and res.saved = true then
        m.syncStatusLabel.text = "Save state & SRAM synced across all devices!"
    else
        m.syncStatusLabel.text = "Session active — auto-save runs on exit."
    end if
end sub

sub StopAndClose()
    if m.isClosing then return
    m.isClosing = true
    m.frameTimer.control = "stop"
    m.statusTimer.control = "stop"
    if m.sessionId <> "" then
        t = CreateObject("roSGNode", "GameSessionTask")
        t.hostUrl = m.top.hostUrl
        t.token = m.top.token
        t.action = "stop"
        t.sessionId = m.sessionId
        t.observeField("result", "OnStopTaskResult")
        t.control = "RUN"
        m.stopTask = t
    else
        m.top.gameClosed = true
    end if
end sub

sub OnStopTaskResult()
    m.top.gameClosed = true
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "back" then
        StopAndClose()
        return true
    else if key = "right" then
        if m.hudIdx < m.hudItems.Count() - 1 then
            m.hudIdx = m.hudIdx + 1
            m.hudItems[m.hudIdx].group.setFocus(true)
            UpdateHudHighlight()
        end if
        return true
    else if key = "left" then
        if m.hudIdx > 0 then
            m.hudIdx = m.hudIdx - 1
            m.hudItems[m.hudIdx].group.setFocus(true)
            UpdateHudHighlight()
        end if
        return true
    else if key = "OK" then
        if m.hudIdx = 0 then
            m.qrVisible = not m.qrVisible
            ApplyQrLayout()
        else if m.hudIdx = 1 then
            TriggerSaveNow()
        else if m.hudIdx = 2 then
            StopAndClose()
        end if
        return true
    end if
    return false
end function
