sub Init()
    m.top.functionName = "RunSelectProfile"
end sub

sub RunSelectProfile()
    validated = LsValidateLocalHostUrl(m.top.hostUrl, 8765)
    if not validated.ok then
        m.top.result = { ok: false, error: validated.error }
        return
    end if
    resp = LsHttpPostJson(
        validated.url + "/api/profiles/select",
        { profileId: m.top.profileId },
        m.top.token,
        5000
    )
    m.top.result = {
        ok: resp.ok,
        profileId: m.top.profileId,
        error: resp.error
    }
end sub
