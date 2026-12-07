sub Init()
    m.videoPlayer = m.top.findNode("videoPlayer")
    m.audioPlayer = m.top.findNode("audioPlayer")
    m.audioUiGroup = m.top.findNode("audioUiGroup")
    m.audioCover = m.top.findNode("audioCover")
    m.audioTitleLabel = m.top.findNode("audioTitleLabel")
    m.audioSubtitleLabel = m.top.findNode("audioSubtitleLabel")
    m.audioStateLabel = m.top.findNode("audioStateLabel")
    m.audioProgressFill = m.top.findNode("audioProgressFill")
    m.audioTimeLabel = m.top.findNode("audioTimeLabel")
    m.audioControls = m.top.findNode("audioControls")
    m.syncTimer = m.top.findNode("syncTimer")

    m.audioControls.buttons = [
        "Pause / Play",
        "Rewind 10s",
        "Forward 10s",
        "Back to Library"
    ]

    m.videoPlayer.observeField("state", "OnVideoStateChanged")
    m.videoPlayer.observeField("position", "OnVideoPositionChanged")
    m.audioPlayer.observeField("state", "OnAudioStateChanged")
    m.audioPlayer.observeField("position", "OnAudioPositionChanged")
    m.audioControls.observeField("buttonSelected", "OnAudioControlSelected")
    m.syncTimer.observeField("fire", "OnSyncTimerFire")

    m.currentItem = invalid
    m.isAudioMode = false
    m.lastKnownPosSec = 0
    m.lastKnownDurSec = 0
    m.lastSyncedPosSec = 0
    m.activeSyncTask = invalid
end sub

sub OnPlayRequestChanged()
    req = m.top.playRequest
    if req = invalid or req.item = invalid then return

    it = req.item
    fromBeginning = (req.fromBeginning = true)
    m.currentItem = it
    m.isAudioMode = (it.mediaType = "AUDIO")
    m.lastSyncedPosSec = 0

    durSec = 0
    if it.durationMs <> invalid and it.durationMs > 0 then durSec = Int(it.durationMs / 1000)
    m.lastKnownDurSec = durSec

    startPosSec = 0
    if not fromBeginning and it.playbackPositionMs <> invalid and it.playbackPositionMs > 5000 and it.watchStatus <> "WATCHED" then
        startPosSec = Int(it.playbackPositionMs / 1000)
    end if
    m.lastKnownPosSec = startPosSec

    content = CreateObject("roSGNode", "ContentNode")
    content.Title = it.title
    content.Url = it.streamUrl
    content.StreamFormat = it.streamFormat
    if m.top.token <> "" then
        content.HttpHeaders = { "Authorization": "Bearer " + m.top.token }
    end if
    if startPosSec > 0 then
        content.PlayStart = startPosSec
    end if

    if m.isAudioMode then
        m.videoPlayer.control = "stop"
        m.videoPlayer.visible = false
        m.audioUiGroup.visible = true

        m.audioCover.uri = it.posterUrl
        m.audioTitleLabel.text = it.title
        subParts = []
        if it.subtitle <> invalid and it.subtitle <> "" then subParts.Push(it.subtitle)
        if it.genresText <> invalid and it.genresText <> "" then subParts.Push(it.genresText)
        if it.codecBadge <> invalid and it.codecBadge <> "" then subParts.Push(it.codecBadge)
        m.audioSubtitleLabel.text = LsJoin(subParts, "  •  ")
        m.audioStateLabel.text = "Buffering local audio..."
        UpdateAudioProgressUi(startPosSec, durSec)

        m.audioPlayer.content = content
        m.audioPlayer.control = "play"
        m.audioControls.setFocus(true)
    else
        m.audioPlayer.control = "stop"
        m.audioUiGroup.visible = false
        m.videoPlayer.visible = true
        m.videoPlayer.enableUI = true

        if it.hasSubtitles = true and it.subtitleUrl <> invalid and it.subtitleUrl <> "" then
            subLbl = it.subtitleLabel
            if subLbl = invalid or subLbl = "" then subLbl = "Subtitles"
            content.SubtitleTracks = [
                {
                    TrackName: it.subtitleUrl,
                    Language: "eng",
                    Description: subLbl
                }
            ]
        end if

        m.videoPlayer.content = content
        m.videoPlayer.control = "play"
        m.videoPlayer.setFocus(true)
    end if

    m.syncTimer.control = "start"
end sub

sub StopAndClose(markFinished = false as boolean)
    m.syncTimer.control = "stop"
    SyncCurrentProgress(markFinished)

    if m.isAudioMode then
        m.audioPlayer.control = "stop"
        m.audioUiGroup.visible = false
    else
        m.videoPlayer.control = "stop"
        m.videoPlayer.visible = false
    end if
    m.top.playbackClosed = true
end sub

sub OnVideoPositionChanged()
    curPos = m.videoPlayer.position
    if curPos <> invalid then m.lastKnownPosSec = Int(curPos)
    dur = m.videoPlayer.duration
    if dur <> invalid and dur > 0 then m.lastKnownDurSec = Int(dur)
end sub

sub OnAudioPositionChanged()
    curPos = m.audioPlayer.position
    if curPos <> invalid then m.lastKnownPosSec = Int(curPos)
    dur = m.audioPlayer.duration
    if dur <> invalid and dur > 0 then m.lastKnownDurSec = Int(dur)
    UpdateAudioProgressUi(m.lastKnownPosSec, m.lastKnownDurSec)
end sub

sub UpdateAudioProgressUi(posSec as integer, durSec as integer)
    if durSec > 0 then
        ratio = posSec / durSec
        if ratio < 0 then ratio = 0
        if ratio > 1 then ratio = 1
        m.audioProgressFill.width = Int(900 * ratio)
        m.audioTimeLabel.text = LsFormatClockSec(posSec) + " / " + LsFormatClockSec(durSec)
    else
        m.audioProgressFill.width = 0
        m.audioTimeLabel.text = LsFormatClockSec(posSec)
    end if
end sub

sub OnVideoStateChanged()
    st = m.videoPlayer.state
    if st = "paused" then
        SyncCurrentProgress(false)
    else if st = "finished" then
        StopAndClose(true)
    else if st = "error" then
        errMsg = m.videoPlayer.errorMsg
        if errMsg = invalid or errMsg = "" then errMsg = "Playback error on local stream."
        m.syncTimer.control = "stop"
        m.videoPlayer.visible = false
        m.top.progressSaved = { error: errMsg }
        m.top.playbackClosed = true
    end if
end sub

sub OnAudioStateChanged()
    st = m.audioPlayer.state
    if st = "playing" then
        m.audioStateLabel.text = "Playing"
        m.audioStateLabel.color = "0x00FF87FF"
    else if st = "paused" then
        m.audioStateLabel.text = "Paused"
        m.audioStateLabel.color = "0xFFD15CFF"
        SyncCurrentProgress(false)
    else if st = "buffering" then
        m.audioStateLabel.text = "Buffering..."
        m.audioStateLabel.color = "0x00E5FFFF"
    else if st = "finished" then
        StopAndClose(true)
    else if st = "error" then
        m.audioStateLabel.text = "Audio playback error"
        m.audioStateLabel.color = "0xFF6B6BFF"
    end if
end sub

sub OnAudioControlSelected()
    idx = m.audioControls.buttonSelected
    if idx = 0 then
        ToggleAudioPlayPause()
    else if idx = 1 then
        SeekAudioDelta(-10)
    else if idx = 2 then
        SeekAudioDelta(10)
    else if idx = 3 then
        StopAndClose(false)
    end if
end sub

sub ToggleAudioPlayPause()
    if m.audioPlayer.state = "playing" then
        m.audioPlayer.control = "pause"
    else if m.audioPlayer.state = "paused" then
        m.audioPlayer.control = "resume"
    else
        m.audioPlayer.control = "play"
    end if
end sub

sub SeekAudioDelta(deltaSec as integer)
    target = m.lastKnownPosSec + deltaSec
    if target < 0 then target = 0
    if m.lastKnownDurSec > 0 and target > m.lastKnownDurSec then target = m.lastKnownDurSec
    m.audioPlayer.seek = target
    m.lastKnownPosSec = target
    UpdateAudioProgressUi(target, m.lastKnownDurSec)
end sub

sub OnSyncTimerFire()
    SyncCurrentProgress(false)
end sub

sub SyncCurrentProgress(forceFinished as boolean)
    if m.currentItem = invalid then return
    if m.top.hostUrl = "" then return

    posMs = m.lastKnownPosSec * 1000
    durMs = m.lastKnownDurSec * 1000
    if durMs <= 0 and m.currentItem.durationMs <> invalid then durMs = m.currentItem.durationMs

    status = "IN_PROGRESS"
    if forceFinished or (durMs > 0 and posMs >= durMs * 0.90) then
        status = "WATCHED"
        if forceFinished and durMs > 0 then posMs = durMs
    else if posMs <= 3000 then
        status = m.currentItem.watchStatus
        if status = invalid or status = "" then status = "UNWATCHED"
    end if

    deltaSec = m.lastKnownPosSec - m.lastSyncedPosSec
    if deltaSec < 0 or deltaSec > 120 then deltaSec = 0
    deltaMs = deltaSec * 1000
    m.lastSyncedPosSec = m.lastKnownPosSec

    t = CreateObject("roSGNode", "SyncProgressTask")
    t.hostUrl = m.top.hostUrl
    t.token = m.top.token
    t.itemId = m.currentItem.id
    t.action = "progress"
    t.positionMs = posMs
    t.durationMs = durMs
    t.watchStatus = status
    t.watchedDeltaMs = deltaMs
    t.profileId = m.top.profileId
    t.profileName = m.top.profileName
    t.title = m.currentItem.title
    t.mediaType = m.currentItem.mediaType
    t.control = "RUN"
    m.activeSyncTask = t

    m.top.progressSaved = {
        itemId: m.currentItem.id,
        positionMs: posMs,
        durationMs: durMs,
        watchStatus: status
    }
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "back" then
        StopAndClose(false)
        return true
    end if
    if m.isAudioMode then
        if key = "play" then
            ToggleAudioPlayPause()
            return true
        else if key = "fastforward" then
            SeekAudioDelta(15)
            return true
        else if key = "rewind" then
            SeekAudioDelta(-15)
            return true
        end if
    end if
    return false
end function
