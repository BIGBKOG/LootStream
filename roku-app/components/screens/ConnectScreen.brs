sub Init()
    m.hostList = m.top.findNode("hostList")
    m.scanHintLabel = m.top.findNode("scanHintLabel")
    m.emptyHostsLabel = m.top.findNode("emptyHostsLabel")
    m.actionButtons = m.top.findNode("actionButtons")
    m.statusBanner = m.top.findNode("statusBanner")
    m.statusLabel = m.top.findNode("statusLabel")

    m.rawHosts = []

    m.actionButtons.buttons = [
        "Scan Local Wi-Fi / LAN",
        "Enter Local IP Address",
        "Connect with 6-Digit Code"
    ]

    m.hostList.observeField("itemSelected", "OnHostSelected")
    m.actionButtons.observeField("buttonSelected", "OnActionButtonSelected")

    m.actionButtons.setFocus(true)
end sub

sub FocusDefault()
    if m.rawHosts <> invalid and m.rawHosts.Count() > 0 then
        m.hostList.setFocus(true)
    else
        m.actionButtons.setFocus(true)
    end if
end sub

sub OnHostsChanged()
    hosts = m.top.hosts
    if hosts = invalid then hosts = []
    m.rawHosts = hosts

    root = CreateObject("roSGNode", "ContentNode")
    for each h in hosts
        node = CreateObject("roSGNode", "ContentNode")
        pinTag = "Open / 6-Digit"
        if h.requiresPin = true then pinTag = "PIN / 6-Digit"
        cntStr = ""
        if h.itemCount <> invalid then cntStr = "  •  " + LsAsString(h.itemCount) + " items"
        node.title = h.serverName + "  (" + h.hostPlatform + cntStr + ")"
        node.description = h.url + "  •  " + pinTag
        root.appendChild(node)
    end for

    m.hostList.content = root
    hasHosts = (hosts.Count() > 0)
    m.hostList.visible = hasHosts
    m.emptyHostsLabel.visible = (not hasHosts) and (not m.top.isScanning)

    if hasHosts then
        m.scanHintLabel.text = "Found " + hosts.Count().ToStr() + " local LootStream host(s). Press OK to pair."
        if not m.actionButtons.hasFocus() then m.hostList.setFocus(true)
    else if not m.top.isScanning then
        m.scanHintLabel.text = "No LootStream hosts detected via UDP :8766."
    end if
end sub

sub OnScanningChanged()
    if m.top.isScanning = true then
        m.scanHintLabel.text = "Scanning your home Wi-Fi / LAN for LootStream PC hosts..."
        m.emptyHostsLabel.visible = false
    else
        if m.rawHosts.Count() = 0 then
            m.emptyHostsLabel.visible = true
            m.scanHintLabel.text = "No LootStream hosts detected via UDP :8766."
        end if
    end if
end sub

sub OnStatusChanged()
    msg = ""
    if m.top.statusMessage <> invalid then msg = m.top.statusMessage
    m.statusLabel.text = msg
    if m.top.statusIsError = true then
        m.statusLabel.color = "0xFF6B6BFF"
        m.statusBanner.color = "0x2B1424FF"
    else
        m.statusLabel.color = "0x00E5FFFF"
        m.statusBanner.color = "0x14203CFF"
    end if
end sub

sub OnHostSelected()
    idx = m.hostList.itemSelected
    if idx < 0 or idx >= m.rawHosts.Count() then return
    m.top.selectedHost = m.rawHosts[idx]
end sub

sub OnActionButtonSelected()
    idx = m.actionButtons.buttonSelected
    if idx = 0 then
        m.top.requestScan = true
    else if idx = 1 then
        m.top.requestManualIp = true
    else if idx = 2 then
        m.top.requestQuickCode = true
    end if
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "right" and m.hostList.hasFocus() then
        m.actionButtons.setFocus(true)
        return true
    else if key = "left" and m.actionButtons.hasFocus() and m.rawHosts.Count() > 0 then
        m.hostList.setFocus(true)
        return true
    end if
    return false
end function
