using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Reflection;
using System.Security.AccessControl;
using System.Security.Cryptography;
using System.Security.Principal;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;
using System.Windows.Forms.Integration;
using Microsoft.Win32;

[assembly: AssemblyVersion("2.1.0.0")]
[assembly: AssemblyFileVersion("2.1.0.0")]

namespace LootStreamHost
{
    public class PairedDeviceInfo
    {
        public string deviceName { get; set; }
        public long pairedAt { get; set; }
    }

    public class HostProfileInfo
    {
        public string id { get; set; }
        public string name { get; set; }
        public string maxRating { get; set; }
        public string avatarColorHex { get; set; }
        public bool isDefault { get; set; }
        public long createdAt { get; set; }
        public long updatedAt { get; set; }
    }

    public class MediaMetadataInfo
    {
        public string Title { get; set; }
        public string MediaType { get; set; }
        public string PosterUrl { get; set; }
        public string BackdropUrl { get; set; }
        public string SeriesPosterUrl { get; set; }
        public string SeriesOverview { get; set; }
        public string Overview { get; set; }
        public int? ReleaseYear { get; set; }
        public double? CommunityRating { get; set; }
        public string ContentRating { get; set; }
        public List<string> Genres { get; set; }
        public List<string> Cast { get; set; }
        public string Director { get; set; }
        public string ImdbId { get; set; }
        public string TmdbId { get; set; }
        public string ProviderName { get; set; }
        public bool IsManualOverride { get; set; }
        public long UpdatedAt { get; set; }

        public MediaMetadataInfo()
        {
            ContentRating = "";
            Genres = new List<string>();
            Cast = new List<string>();
        }
    }

    public class HostState
    {
        public string ServerId { get; set; }
        public string ServerName { get; set; }
        public int Port { get; set; }
        public string Pin { get; set; }
        public List<string> Folders { get; set; }
        public List<string> ValidTokens { get; set; }
        public List<PairedDeviceInfo> PairedDevices { get; set; }
        public Dictionary<string, ItemProgress> Progress { get; set; }
        public Dictionary<string, MediaMetadataInfo> MetadataById { get; set; }
        public List<HostProfileInfo> Profiles { get; set; }
        public string ActiveProfileId { get; set; }
        public bool ProfileSetupCompleted { get; set; }
        public List<WatchEventInfo> WatchEvents { get; set; }
        public bool? AutoCheckUpdates { get; set; }
        public long LastUpdateCheckAt { get; set; }
        public string InstalledUpdateStamp { get; set; }
        public string DismissedUpdateStamp { get; set; }
        public bool UseHttps { get; set; }
        public string HttpsCertThumbprint { get; set; }
        public bool? UdpDiscoveryEnabled { get; set; }
        public bool? AutoWebFallbackOnDecodeFail { get; set; }
        public bool? PreferWebTheaterPlayer { get; set; }
        public string RetroArchPath { get; set; }
        public string RetroArchCoresDir { get; set; }
        public bool? PreferNativeRetroArch { get; set; }
        public bool? RemoteAccessTailscaleEnabled { get; set; }
        public string TranscodeVendor { get; set; }
        public string TranscodeCodec { get; set; }
        public int? TranscodeMaxHeight { get; set; }
        public string TranscodeBitrate { get; set; }
        public bool? TranscodeHwDecode { get; set; }

        public HostState()
        {
            ServerId = Guid.NewGuid().ToString("N").Substring(0, 12);
            ServerName = Environment.MachineName + " LootStream";
            Port = 8765;
            Pin = "";
            Folders = new List<string>();
            ValidTokens = new List<string>();
            PairedDevices = new List<PairedDeviceInfo>();
            Progress = new Dictionary<string, ItemProgress>();
            MetadataById = new Dictionary<string, MediaMetadataInfo>();
            Profiles = new List<HostProfileInfo>();
            ActiveProfileId = "";
            ProfileSetupCompleted = false;
            WatchEvents = new List<WatchEventInfo>();
            AutoCheckUpdates = true;
            LastUpdateCheckAt = 0;
            InstalledUpdateStamp = "";
            DismissedUpdateStamp = "";
            UseHttps = false;
            HttpsCertThumbprint = "";
            UdpDiscoveryEnabled = true;
            AutoWebFallbackOnDecodeFail = true;
            PreferWebTheaterPlayer = false;
            RetroArchPath = "";
            RetroArchCoresDir = "";
            PreferNativeRetroArch = false;
            RemoteAccessTailscaleEnabled = false;
            TranscodeVendor = "auto";
            TranscodeCodec = "h264";
            TranscodeMaxHeight = 1080;
            TranscodeBitrate = "8M";
            TranscodeHwDecode = true;
        }
    }

    public class WatchEventInfo
    {
        public string id { get; set; }
        public string clientEventId { get; set; }
        public string profileId { get; set; }
        public string profileName { get; set; }
        public string itemId { get; set; }
        public string title { get; set; }
        public string mediaType { get; set; }
        public List<string> genres { get; set; }
        public long watchedMs { get; set; }
        public long startedAtMs { get; set; }
        public long timestampMs { get; set; }
        public int hourOfDay { get; set; }
        public int dayOfWeek { get; set; }

        public WatchEventInfo()
        {
            genres = new List<string>();
        }
    }

    public class ItemProgress
    {
        public long PlaybackPositionMs { get; set; }
        public long DurationMs { get; set; }
        public string WatchStatus { get; set; }
        public bool IsFavorite { get; set; }
        public int PlayCount { get; set; }
        public long LastPlayedAt { get; set; }
    }

    public class MediaEntry
    {
        public string Id { get; set; }
        public string FilePath { get; set; }
        public string PosterPath { get; set; }
        public string BackdropPath { get; set; }
        public string Title { get; set; }
        public string Subtitle { get; set; }
        public string MediaType { get; set; }
        public string RomSystem { get; set; }
        public string CodecBadge { get; set; }
        public int? ReleaseYear { get; set; }
        public string SeriesName { get; set; }
        public int? SeasonNumber { get; set; }
        public int? EpisodeNumber { get; set; }
        public long FileSizeBytes { get; set; }
        public long AddedAt { get; set; }
    }

    public sealed class SetupOptions
    {
        public string InstallDir { get; set; }
        public List<string> InitialFolders { get; set; }
        public string InitialProfileName { get; set; }
        public string InitialProfileMaxRating { get; set; }
        public bool CreateShortcuts { get; set; }
        public bool LaunchOnStartup { get; set; }
        public bool ConfigureFirewall { get; set; }
        public bool LaunchAfterInstall { get; set; }
        public bool IsSilent { get; set; }

        public SetupOptions()
        {
            InstallDir = SelfInstaller.GetSavedOrDefaultInstallDir();
            InitialFolders = SelfInstaller.GetDefaultOrExistingFolders();
            InitialProfileName = "";
            InitialProfileMaxRating = "NC-17";
            CreateShortcuts = true;
            LaunchOnStartup = true;
            ConfigureFirewall = true;
            LaunchAfterInstall = true;
            IsSilent = false;
        }
    }

    public static class SelfInstaller
    {
        public const string AppVersion = "2.1.0";
        public const string AppDisplayName = "LootStream Host";
        private const string UninstallRegKey = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\LootStreamHost";
        private const string RunRegKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        private const string RunValueName = "LootStreamHost";

        public static string GetAppDataDir()
        {
            return Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
                "LootStreamHost"
            );
        }

        public static string GetDefaultInstallDir()
        {
            string localApp = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            return Path.Combine(localApp, "LootStreamHost");
        }

        public static string GetSavedOrDefaultInstallDir()
        {
            try
            {
                using (RegistryKey key = Registry.CurrentUser.OpenSubKey(UninstallRegKey))
                {
                    if (key != null)
                    {
                        string loc = key.GetValue("InstallLocation") as string;
                        if (!string.IsNullOrEmpty(loc)) return loc;
                    }
                }
            }
            catch { }
            return GetDefaultInstallDir();
        }

        public static string GetInstalledExePath()
        {
            return Path.Combine(GetSavedOrDefaultInstallDir(), "LootStreamHost.exe");
        }

        public static string GetInstalledExePath(string installDir)
        {
            return Path.Combine(installDir, "LootStreamHost.exe");
        }

        public static bool IsAlreadyInstalled()
        {
            return File.Exists(GetInstalledExePath());
        }

        public static bool IsRunningFromInstallDir()
        {
            try
            {
                string current = Path.GetFullPath(Application.ExecutablePath);
                string installed = Path.GetFullPath(GetInstalledExePath());
                return string.Equals(current, installed, StringComparison.OrdinalIgnoreCase);
            }
            catch
            {
                return true;
            }
        }

        public static List<string> GetDefaultOrExistingFolders()
        {
            List<string> list = new List<string>();
            try
            {
                string statePath = Path.Combine(GetAppDataDir(), "state.json");
                if (File.Exists(statePath))
                {
                    JavaScriptSerializer ser = new JavaScriptSerializer();
                    HostState st = ser.Deserialize<HostState>(File.ReadAllText(statePath, Encoding.UTF8));
                    if (st != null && st.Folders != null)
                    {
                        foreach (string f in st.Folders)
                        {
                            if (!string.IsNullOrEmpty(f) && Directory.Exists(f) && !list.Contains(f))
                            {
                                list.Add(f);
                            }
                        }
                    }
                }
            }
            catch { }

            if (list.Count == 0)
            {
                string videos = Environment.GetFolderPath(Environment.SpecialFolder.MyVideos);
                string music = Environment.GetFolderPath(Environment.SpecialFolder.MyMusic);
                if (!string.IsNullOrEmpty(videos) && Directory.Exists(videos)) list.Add(videos);
                if (!string.IsNullOrEmpty(music) && Directory.Exists(music)) list.Add(music);
            }
            return list;
        }

        public static bool HandleInstallerArgsOrPrompt(string[] args)
        {
            bool forceInstall = false;
            bool forceUninstall = false;
            bool portableMode = false;
            bool silentMode = false;
            bool relaunchAfterInstall = false;
            int waitPid = 0;
            string cliProfileName = "";
            string cliProfileRating = "";

            if (args != null)
            {
                for (int i = 0; i < args.Length; i++)
                {
                    string arg = args[i];
                    if (string.Equals(arg, "--install", StringComparison.OrdinalIgnoreCase)) forceInstall = true;
                    else if (string.Equals(arg, "--uninstall", StringComparison.OrdinalIgnoreCase)) forceUninstall = true;
                    else if (string.Equals(arg, "--portable", StringComparison.OrdinalIgnoreCase)) portableMode = true;
                    else if (string.Equals(arg, "--silent", StringComparison.OrdinalIgnoreCase)) silentMode = true;
                    else if (string.Equals(arg, "--relaunch", StringComparison.OrdinalIgnoreCase)) relaunchAfterInstall = true;
                    else if (string.Equals(arg, "--wait-pid", StringComparison.OrdinalIgnoreCase) && i + 1 < args.Length)
                    {
                        int parsedPid;
                        if (int.TryParse(args[i + 1], out parsedPid)) waitPid = parsedPid;
                        i++;
                    }
                    else if (string.Equals(arg, "--profile-name", StringComparison.OrdinalIgnoreCase) && i + 1 < args.Length)
                    {
                        cliProfileName = (args[i + 1] ?? "").Trim();
                        i++;
                    }
                    else if (string.Equals(arg, "--profile-rating", StringComparison.OrdinalIgnoreCase) && i + 1 < args.Length)
                    {
                        cliProfileRating = (args[i + 1] ?? "").Trim();
                        i++;
                    }
                }
            }

            if (waitPid > 0)
            {
                try
                {
                    Process parentProc = Process.GetProcessById(waitPid);
                    if (parentProc != null && !parentProc.HasExited)
                    {
                        parentProc.WaitForExit(10000);
                    }
                }
                catch { }
            }

            if (forceUninstall)
            {
                if (silentMode) PerformUninstall(false, false);
                else ShowUninstallWizard();
                return false;
            }

            if (forceInstall)
            {
                SetupOptions opts = new SetupOptions();
                opts.IsSilent = silentMode;
                opts.LaunchAfterInstall = !silentMode || relaunchAfterInstall;
                if (!string.IsNullOrEmpty(cliProfileName)) opts.InitialProfileName = cliProfileName;
                if (!string.IsNullOrEmpty(cliProfileRating)) opts.InitialProfileMaxRating = cliProfileRating;
                PerformInstall(opts, null);
                return false;
            }

            if (!portableMode && !IsRunningFromInstallDir())
            {
                using (SetupWizardForm wizard = new SetupWizardForm())
                {
                    DialogResult res = wizard.ShowDialog();
                    if (wizard.Action == SetupWizardForm.WizardAction.RunPortable)
                    {
                        return true;
                    }
                    if (wizard.Action == SetupWizardForm.WizardAction.Uninstall)
                    {
                        ShowUninstallWizard();
                    }
                    return false;
                }
            }

            if (!string.IsNullOrEmpty(cliProfileName) || !string.IsNullOrEmpty(cliProfileRating))
            {
                SaveInitialProfileToState(cliProfileName, cliProfileRating);
            }

            return true;
        }

        private static string NormalizeSetupProfileRating(string raw)
        {
            string s = (raw ?? "").Trim().ToUpperInvariant().Replace(" ", "").Replace("_", "-");
            if (s == "G") return "G";
            if (s == "PG") return "PG";
            if (s == "PG-13" || s == "PG13") return "PG-13";
            if (s == "R") return "R";
            return "NC-17";
        }

        public static void SaveInitialProfileToState(string profileName, string maxRating)
        {
            string cleanName = (profileName ?? "").Trim();
            if (cleanName.Length > 32) cleanName = cleanName.Substring(0, 32);
            string normRating = NormalizeSetupProfileRating(maxRating);
            if (string.IsNullOrEmpty(cleanName) && string.IsNullOrEmpty(maxRating)) return;
            try
            {
                string appData = GetAppDataDir();
                Directory.CreateDirectory(appData);
                string statePath = Path.Combine(appData, "state.json");
                JavaScriptSerializer ser = new JavaScriptSerializer();
                ser.MaxJsonLength = 32 * 1024 * 1024;
                HostState state = null;
                if (File.Exists(statePath))
                {
                    try { state = ser.Deserialize<HostState>(File.ReadAllText(statePath, Encoding.UTF8)); }
                    catch { state = null; }
                }
                if (state == null) state = new HostState();
                if (state.Profiles == null) state.Profiles = new List<HostProfileInfo>();
                long nowMs = (long)(DateTime.UtcNow - new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc)).TotalMilliseconds;
                if (state.Profiles.Count == 0)
                {
                    string useName = !string.IsNullOrEmpty(cleanName) ? cleanName : "Main";
                    HostProfileInfo hp = new HostProfileInfo();
                    hp.id = "main";
                    hp.name = useName;
                    hp.maxRating = normRating;
                    hp.avatarColorHex = "#00E5FF";
                    hp.isDefault = true;
                    hp.createdAt = nowMs;
                    hp.updatedAt = nowMs;
                    state.Profiles.Add(hp);
                    state.ActiveProfileId = hp.id;
                }
                else
                {
                    HostProfileInfo target = state.Profiles[0];
                    foreach (HostProfileInfo p in state.Profiles)
                    {
                        if (p.id == state.ActiveProfileId) { target = p; break; }
                    }
                    if (!string.IsNullOrEmpty(cleanName)) target.name = cleanName;
                    target.maxRating = normRating;
                    target.updatedAt = nowMs;
                    state.ActiveProfileId = target.id;
                }
                state.ProfileSetupCompleted = true;
                File.WriteAllText(statePath, ser.Serialize(state), Encoding.UTF8);
            }
            catch { }
        }

        public static void SaveInitialFoldersToState(List<string> folders)
        {
            if (folders == null) return;
            try
            {
                string appData = GetAppDataDir();
                Directory.CreateDirectory(appData);
                string statePath = Path.Combine(appData, "state.json");
                JavaScriptSerializer ser = new JavaScriptSerializer();
                ser.MaxJsonLength = 32 * 1024 * 1024;

                HostState state = null;
                if (File.Exists(statePath))
                {
                    try { state = ser.Deserialize<HostState>(File.ReadAllText(statePath, Encoding.UTF8)); }
                    catch { state = null; }
                }
                if (state == null) state = new HostState();
                state.Folders = new List<string>();
                foreach (string folder in folders)
                {
                    if (!string.IsNullOrEmpty(folder) && Directory.Exists(folder))
                    {
                        string full = Path.GetFullPath(folder);
                        if (!state.Folders.Contains(full)) state.Folders.Add(full);
                    }
                }
                File.WriteAllText(statePath, ser.Serialize(state), Encoding.UTF8);
            }
            catch { }
        }

        public static bool PerformInstall(SetupOptions options, Action<int, string> progressCallback)
        {
            Action<int, string> report = delegate(int pct, string msg)
            {
                if (progressCallback != null) progressCallback(pct, msg);
            };

            try
            {
                string installDir = string.IsNullOrEmpty(options.InstallDir)
                    ? GetDefaultInstallDir()
                    : Path.GetFullPath(options.InstallDir.Trim());
                string targetExe = GetInstalledExePath(installDir);

                report(12, "Creating install directory...");
                Directory.CreateDirectory(installDir);

                report(28, "Copying LootStream Host executable...");
                string sourceExe = Path.GetFullPath(Application.ExecutablePath);
                if (!string.Equals(sourceExe, Path.GetFullPath(targetExe), StringComparison.OrdinalIgnoreCase))
                {
                    StopOtherRunningInstances();
                    Thread.Sleep(300);
                    IOException lastCopyErr = null;
                    bool copied = false;
                    for (int attempt = 0; attempt < 6; attempt++)
                    {
                        try
                        {
                            File.Copy(sourceExe, targetExe, true);
                            copied = true;
                            break;
                        }
                        catch (IOException ioEx)
                        {
                            lastCopyErr = ioEx;
                            Thread.Sleep(350);
                            StopOtherRunningInstances();
                        }
                    }
                    if (!copied && lastCopyErr != null) throw lastCopyErr;
                }

                report(46, "Saving shared media folders & host profile...");
                SaveInitialFoldersToState(options.InitialFolders);
                if (!string.IsNullOrEmpty(options.InitialProfileName) || !string.IsNullOrEmpty(options.InitialProfileMaxRating))
                {
                    SaveInitialProfileToState(options.InitialProfileName, options.InitialProfileMaxRating);
                }

                if (options.CreateShortcuts)
                {
                    report(62, "Creating Desktop & Start Menu shortcuts...");
                    string desktopDir = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory);
                    string legacyDesktopShortcut = Path.Combine(desktopDir, "LootStream Host.lnk");
                    try { if (File.Exists(legacyDesktopShortcut)) File.Delete(legacyDesktopShortcut); } catch { }
                    CreateShortcut(
                        Path.Combine(desktopDir, "LootStream.lnk"),
                        targetExe,
                        installDir,
                        "LootStream Personal Media Host & Media Center"
                    );

                    string startMenuDir = Path.Combine(
                        Environment.GetFolderPath(Environment.SpecialFolder.Programs),
                        "LootStream Host"
                    );
                    Directory.CreateDirectory(startMenuDir);
                    CreateShortcut(
                        Path.Combine(startMenuDir, "LootStream.lnk"),
                        targetExe,
                        installDir,
                        "LootStream Personal Media Host & Media Center"
                    );
                    CreateShortcut(
                        Path.Combine(startMenuDir, "Uninstall LootStream Host.lnk"),
                        targetExe,
                        installDir,
                        "Uninstall LootStream Host",
                        "--uninstall"
                    );
                }

                report(78, "Registering Windows Apps entry & startup preference...");
                RegisterUninstallEntry(targetExe, installDir);
                SetLaunchOnStartup(options.LaunchOnStartup, targetExe);

                if (options.ConfigureFirewall)
                {
                    report(90, "Configuring Windows Firewall & LAN access (TCP 8765 / UDP 8766)...");
                    TryAddFirewallRule(8765);
                }

                report(100, "Setup complete! Launching LootStream Host...");
                if (options.LaunchAfterInstall)
                {
                    Process.Start(new ProcessStartInfo
                    {
                        FileName = targetExe,
                        WorkingDirectory = installDir,
                        UseShellExecute = true
                    });
                }
                else if (!options.IsSilent && progressCallback == null)
                {
                    MessageBox.Show(
                        "LootStream Host was installed to:\n" + targetExe,
                        "LootStream Host Installed",
                        MessageBoxButtons.OK,
                        MessageBoxIcon.Information
                    );
                }
                return true;
            }
            catch (Exception ex)
            {
                if (!options.IsSilent)
                {
                    MessageBox.Show(
                        "Installation failed: " + ex.Message,
                        "LootStream Host Setup Error",
                        MessageBoxButtons.OK,
                        MessageBoxIcon.Error
                    );
                }
                return false;
            }
        }

        public static void ShowUninstallWizard()
        {
            using (UninstallForm dlg = new UninstallForm())
            {
                if (dlg.ShowDialog() == DialogResult.Yes)
                {
                    PerformUninstall(dlg.PurgeSettings, true);
                }
            }
        }

        public static void PerformUninstall(bool purgeSettings, bool showCompletionDialog)
        {
            try
            {
                StopOtherRunningInstances();

                string desktopDir = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory);
                string desktopShortcut = Path.Combine(desktopDir, "LootStream.lnk");
                if (File.Exists(desktopShortcut)) File.Delete(desktopShortcut);
                string legacyDesktopShortcut = Path.Combine(desktopDir, "LootStream Host.lnk");
                if (File.Exists(legacyDesktopShortcut)) File.Delete(legacyDesktopShortcut);

                string startMenuDir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.Programs),
                    "LootStream Host"
                );
                if (Directory.Exists(startMenuDir)) Directory.Delete(startMenuDir, true);

                string installDir = GetSavedOrDefaultInstallDir();
                SetLaunchOnStartup(false, "");

                try
                {
                    Registry.CurrentUser.DeleteSubKeyTree(UninstallRegKey, false);
                }
                catch { }

                if (purgeSettings)
                {
                    try
                    {
                        string appData = GetAppDataDir();
                        if (Directory.Exists(appData)) Directory.Delete(appData, true);
                    }
                    catch { }
                }

                string cleanupCmd = "/c timeout /t 2 /nobreak >nul & rmdir /s /q \"" + installDir + "\"";
                Process.Start(new ProcessStartInfo
                {
                    FileName = "cmd.exe",
                    Arguments = cleanupCmd,
                    WindowStyle = ProcessWindowStyle.Hidden,
                    CreateNoWindow = true
                });

                if (showCompletionDialog)
                {
                    MessageBox.Show(
                        "LootStream Host has been uninstalled cleanly.",
                        "Uninstall Complete",
                        MessageBoxButtons.OK,
                        MessageBoxIcon.Information
                    );
                }
            }
            catch (Exception ex)
            {
                if (showCompletionDialog)
                {
                    MessageBox.Show(
                        "Uninstall warning: " + ex.Message,
                        "Uninstall",
                        MessageBoxButtons.OK,
                        MessageBoxIcon.Warning
                    );
                }
            }
        }

        private static void StopOtherRunningInstances()
        {
            int currentId = Process.GetCurrentProcess().Id;
            string currentName = Process.GetCurrentProcess().ProcessName;
            List<Process> targets = new List<Process>();
            targets.AddRange(Process.GetProcessesByName(currentName));
            if (!string.Equals(currentName, "LootStreamHost", StringComparison.OrdinalIgnoreCase))
            {
                targets.AddRange(Process.GetProcessesByName("LootStreamHost"));
            }
            foreach (Process p in targets)
            {
                if (p.Id == currentId) continue;
                try
                {
                    p.CloseMainWindow();
                    if (!p.WaitForExit(1800)) p.Kill();
                }
                catch { }
            }
        }

        public static void SetLaunchOnStartup(bool enable, string exePath)
        {
            try
            {
                using (RegistryKey key = Registry.CurrentUser.OpenSubKey(RunRegKey, true))
                {
                    if (key == null) return;
                    if (enable && !string.IsNullOrEmpty(exePath))
                    {
                        key.SetValue(RunValueName, "\"" + exePath + "\"");
                    }
                    else
                    {
                        key.DeleteValue(RunValueName, false);
                    }
                }
            }
            catch { }
        }

        public static bool IsLaunchOnStartupEnabled()
        {
            try
            {
                using (RegistryKey key = Registry.CurrentUser.OpenSubKey(RunRegKey, false))
                {
                    if (key == null) return false;
                    object val = key.GetValue(RunValueName, null);
                    return val != null && !string.IsNullOrEmpty(val.ToString());
                }
            }
            catch
            {
                return false;
            }
        }

        private static void RegisterUninstallEntry(string exePath, string installDir)
        {
            using (RegistryKey key = Registry.CurrentUser.CreateSubKey(UninstallRegKey))
            {
                if (key == null) return;
                key.SetValue("DisplayName", AppDisplayName);
                key.SetValue("DisplayVersion", AppVersion);
                key.SetValue("Publisher", "LootStream");
                key.SetValue("InstallLocation", installDir);
                key.SetValue("DisplayIcon", exePath);
                key.SetValue("UninstallString", "\"" + exePath + "\" --uninstall");
                key.SetValue("NoModify", 1, RegistryValueKind.DWord);
                key.SetValue("NoRepair", 1, RegistryValueKind.DWord);
            }
        }

        private static void CreateShortcut(string lnkPath, string targetPath, string workingDir, string description, string args = "")
        {
            try
            {
                string psScript =
                    "$ws = New-Object -ComObject WScript.Shell; " +
                    "$sc = $ws.CreateShortcut('" + EscapePs(lnkPath) + "'); " +
                    "$sc.TargetPath = '" + EscapePs(targetPath) + "'; " +
                    "$sc.WorkingDirectory = '" + EscapePs(workingDir) + "'; " +
                    "$sc.Description = '" + EscapePs(description) + "'; " +
                    "$sc.IconLocation = '" + EscapePs(targetPath) + ",0'; " +
                    (string.IsNullOrEmpty(args) ? "" : "$sc.Arguments = '" + EscapePs(args) + "'; ") +
                    "$sc.Save()";

                Process p = Process.Start(new ProcessStartInfo
                {
                    FileName = "powershell.exe",
                    Arguments = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -Command \"" + psScript.Replace("\"", "`\"") + "\"",
                    WindowStyle = ProcessWindowStyle.Hidden,
                    CreateNoWindow = true
                });
                if (p != null) p.WaitForExit(5000);
            }
            catch { }
        }

        private static string EscapePs(string input)
        {
            return (input ?? "").Replace("'", "''");
        }

        public static void TryAddFirewallRule(int port)
        {
            try
            {
                // Run all netsh commands in ONE elevated process (at most a single UAC prompt)
                string combinedArgs = string.Format(
                    "/c netsh advfirewall firewall delete rule name=\"LootStream Host (TCP {0})\" >nul 2>&1 & " +
                    "netsh advfirewall firewall add rule name=\"LootStream Host (TCP {0})\" dir=in action=allow protocol=TCP localport={0} & " +
                    "netsh advfirewall firewall delete rule name=\"LootStream Host Discovery (UDP 8766)\" >nul 2>&1 & " +
                    "netsh advfirewall firewall add rule name=\"LootStream Host Discovery (UDP 8766)\" dir=in action=allow protocol=UDP localport=8766 & " +
                    "netsh http add urlacl url=http://+:{0}/ sddl=D:(A;;GX;;;WD) >nul 2>&1 & " +
                    "netsh http add urlacl url=https://+:{0}/ sddl=D:(A;;GX;;;WD) >nul 2>&1",
                    port
                );
                Process p = Process.Start(new ProcessStartInfo
                {
                    FileName = "cmd.exe",
                    Arguments = combinedArgs,
                    Verb = "runas",
                    WindowStyle = ProcessWindowStyle.Hidden,
                    CreateNoWindow = true,
                    UseShellExecute = true
                });
                if (p != null) p.WaitForExit(8000);
            }
            catch
            {
                // User may decline UAC prompt; local playback and existing bindings still function.
            }
        }

        public static bool GenerateAndBindSelfSignedHttpsCert(int port, string existingThumbprint, out string thumbprint, out string message)
        {
            thumbprint = (existingThumbprint ?? "").Trim();
            message = "";
            string outFile = Path.Combine(Path.GetTempPath(), "lootstream-tls-" + Guid.NewGuid().ToString("N") + ".txt");
            try
            {
                string safeHash = Regex.Replace(thumbprint, @"[^0-9A-Fa-f]", "");
                string ps =
                    "$ErrorActionPreference = 'Stop'; " +
                    "$tp = '" + safeHash + "'; " +
                    "if ([string]::IsNullOrWhiteSpace($tp) -or -not (Test-Path ('Cert:\\LocalMachine\\My\\' + $tp))) { " +
                    "  $dns = @('localhost', '127.0.0.1', $env:COMPUTERNAME); " +
                    "  try { " +
                    "    $ips = [System.Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces() | " +
                    "      Where-Object { $_.OperationalStatus -eq 'Up' -and $_.NetworkInterfaceType -ne 'Loopback' } | " +
                    "      ForEach-Object { $_.GetIPProperties().UnicastAddresses } | " +
                    "      Where-Object { $_.Address.AddressFamily -eq 'InterNetwork' } | " +
                    "      ForEach-Object { $_.Address.ToString() }; " +
                    "    foreach ($ip in $ips) { if ($dns -notcontains $ip) { $dns += $ip } } " +
                    "  } catch {} ; " +
                    "  $cert = New-SelfSignedCertificate -DnsName $dns -CertStoreLocation 'Cert:\\LocalMachine\\My' -FriendlyName 'LootStream Host TLS' -NotAfter (Get-Date).AddYears(3); " +
                    "  $tp = $cert.Thumbprint; " +
                    "} ; " +
                    "netsh http delete sslcert ipport=0.0.0.0:" + port + " | Out-Null; " +
                    "netsh http add sslcert ipport=0.0.0.0:" + port + " certhash=$tp appid='{8B94D055-351F-4484-9B19-6F7B0D6A7B11}' | Out-Null; " +
                    "netsh http add urlacl url=https://+:" + port + "/ sddl='D:(A;;GX;;;WD)' | Out-Null; " +
                    "netsh advfirewall firewall add rule name='LootStream Host (TCP " + port + ")' dir=in action=allow protocol=TCP localport=" + port + " | Out-Null; " +
                    "[System.IO.File]::WriteAllText('" + EscapePs(outFile) + "', $tp);";

                string encodedCmd = Convert.ToBase64String(Encoding.Unicode.GetBytes(ps));
                Process p = Process.Start(new ProcessStartInfo
                {
                    FileName = "powershell.exe",
                    Arguments = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -EncodedCommand " + encodedCmd,
                    Verb = "runas",
                    WindowStyle = ProcessWindowStyle.Hidden,
                    CreateNoWindow = true,
                    UseShellExecute = true
                });
                if (p == null)
                {
                    message = "Could not launch PowerShell to configure HTTPS.";
                    return false;
                }
                p.WaitForExit(20000);
                if (File.Exists(outFile))
                {
                    string readTp = File.ReadAllText(outFile, Encoding.UTF8).Trim();
                    try { File.Delete(outFile); } catch { }
                    if (!string.IsNullOrEmpty(readTp))
                    {
                        thumbprint = readTp;
                        message = "Configured self-signed HTTPS certificate and bound port " + port + ".";
                        return true;
                    }
                }
                message = "HTTPS setup did not complete (administrator prompt may have been cancelled or PowerShell New-SelfSignedCertificate unavailable).";
                return false;
            }
            catch (Exception ex)
            {
                try { if (File.Exists(outFile)) File.Delete(outFile); } catch { }
                message = "HTTPS certificate setup cancelled or failed: " + ex.Message;
                return false;
            }
        }
    }

    internal sealed class SetupWizardForm : Form
    {
        public enum WizardAction
        {
            Cancel,
            Install,
            RunPortable,
            Uninstall
        }

        public WizardAction Action { get; private set; }

        private TextBox _txtInstallDir;
        private ListBox _lstFolders;
        private TextBox _txtProfileName;
        private ComboBox _cmbProfileRating;
        private CheckBox _chkLimitPg13;
        private CheckBox _chkShortcuts;
        private CheckBox _chkStartup;
        private CheckBox _chkFirewall;
        private ProgressBar _progressBar;
        private Label _lblProgress;
        private Button _btnInstall;
        private Button _btnPortable;
        private Button _btnUninstall;
        private Button _btnCancel;
        private Button _btnBrowse;
        private Button _btnAddFolder;
        private Button _btnRemoveFolder;

        public SetupWizardForm()
        {
            Action = WizardAction.Cancel;
            BuildUi();
        }

        private void BuildUi()
        {
            Color bg = Color.FromArgb(8, 12, 21);
            Color surface = Color.FromArgb(17, 24, 41);
            Color surfaceVar = Color.FromArgb(24, 34, 56);
            Color cyan = Color.FromArgb(0, 216, 255);
            Color green = Color.FromArgb(16, 245, 158);
            Color purple = Color.FromArgb(167, 139, 250);
            Color textPrimary = Color.FromArgb(241, 245, 249);
            Color textSecondary = Color.FromArgb(148, 163, 184);

            bool isUpdate = SelfInstaller.IsAlreadyInstalled();

            this.Text = "LootStream Host v" + SelfInstaller.AppVersion + " Setup";
            this.Size = new Size(590, 650);
            this.FormBorderStyle = FormBorderStyle.FixedDialog;
            this.MaximizeBox = false;
            this.MinimizeBox = true;
            this.StartPosition = FormStartPosition.CenterScreen;
            this.BackColor = bg;
            this.ForeColor = textPrimary;
            this.Font = new Font("Segoe UI", 9.5f);
            this.DoubleBuffered = true;
            this.Paint += delegate(object s, PaintEventArgs pe)
            {
                CyberUiAssets.PaintAuroraBackground(pe.Graphics, this.ClientRectangle);
            };
            Icon setupIcon = CyberUiAssets.CreateLootStreamIcon();
            if (setupIcon != null) try { this.Icon = setupIcon; } catch { }

            Panel header = new DoubleBufferedPanel();
            header.Dock = DockStyle.Top;
            header.Height = 82;
            header.BackColor = surface;

            Panel logoBadge = new DoubleBufferedPanel();
            logoBadge.Size = new Size(46, 46);
            logoBadge.Location = new Point(18, 18);
            logoBadge.BackColor = surface;
            logoBadge.Paint += delegate(object s, PaintEventArgs e)
            {
                CyberUiAssets.DrawLootStreamMark(e.Graphics, new RectangleF(0f, 0f, logoBadge.Width, logoBadge.Height));
            };

            Label lblTitle = new Label();
            lblTitle.Text = isUpdate ? "UPDATE LOOTSTREAM HOST" : "LOOTSTREAM HOST SETUP";
            lblTitle.Font = new Font("Segoe UI", 14.5f, FontStyle.Bold);
            lblTitle.ForeColor = cyan;
            lblTitle.BackColor = Color.Transparent;
            lblTitle.Location = new Point(76, 15);
            lblTitle.AutoSize = true;

            Label lblSub = new Label();
            lblSub.Text = "1-Click Personal Media Center (Movies, TV, Music) + Android Wi-Fi / QR Host";
            lblSub.Font = new Font("Segoe UI", 9f);
            lblSub.ForeColor = textSecondary;
            lblSub.BackColor = Color.Transparent;
            lblSub.Location = new Point(77, 44);
            lblSub.AutoSize = true;

            header.Controls.Add(logoBadge);
            header.Controls.Add(lblTitle);
            header.Controls.Add(lblSub);
            this.Controls.Add(header);

            int y = 98;

            Label lblPath = new Label();
            lblPath.Text = "Install Folder";
            lblPath.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            lblPath.ForeColor = textPrimary;
            lblPath.BackColor = Color.Transparent;
            lblPath.Location = new Point(22, y);
            lblPath.AutoSize = true;
            this.Controls.Add(lblPath);

            y += 24;
            _txtInstallDir = new TextBox();
            _txtInstallDir.Text = SelfInstaller.GetSavedOrDefaultInstallDir();
            _txtInstallDir.Location = new Point(22, y);
            _txtInstallDir.Size = new Size(432, 26);
            _txtInstallDir.BackColor = surfaceVar;
            _txtInstallDir.ForeColor = textPrimary;
            _txtInstallDir.BorderStyle = BorderStyle.FixedSingle;
            this.Controls.Add(_txtInstallDir);

            _btnBrowse = new Button();
            _btnBrowse.Text = "Browse...";
            _btnBrowse.Location = new Point(464, y - 1);
            _btnBrowse.Size = new Size(92, 28);
            _btnBrowse.FlatStyle = FlatStyle.Flat;
            _btnBrowse.FlatAppearance.BorderSize = 0;
            _btnBrowse.BackColor = surfaceVar;
            _btnBrowse.ForeColor = cyan;
            _btnBrowse.Click += delegate
            {
                using (FolderBrowserDialog fb = new FolderBrowserDialog())
                {
                    fb.Description = "Choose install folder for LootStream Host";
                    fb.SelectedPath = _txtInstallDir.Text;
                    if (fb.ShowDialog() == DialogResult.OK && !string.IsNullOrEmpty(fb.SelectedPath))
                    {
                        _txtInstallDir.Text = fb.SelectedPath;
                    }
                }
            };
            this.Controls.Add(_btnBrowse);

            y += 40;
            Label lblFolders = new Label();
            lblFolders.Text = "Media Folders to Share (pre-selected automatically - change anytime)";
            lblFolders.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            lblFolders.ForeColor = textPrimary;
            lblFolders.BackColor = Color.Transparent;
            lblFolders.Location = new Point(22, y);
            lblFolders.AutoSize = true;
            this.Controls.Add(lblFolders);

            y += 24;
            _lstFolders = new ListBox();
            _lstFolders.Location = new Point(22, y);
            _lstFolders.Size = new Size(432, 92);
            _lstFolders.BackColor = surface;
            _lstFolders.ForeColor = textPrimary;
            _lstFolders.BorderStyle = BorderStyle.FixedSingle;
            foreach (string f in SelfInstaller.GetDefaultOrExistingFolders())
            {
                _lstFolders.Items.Add(f);
            }
            this.Controls.Add(_lstFolders);

            _btnAddFolder = new Button();
            _btnAddFolder.Text = "+ Add Folder";
            _btnAddFolder.Location = new Point(464, y);
            _btnAddFolder.Size = new Size(92, 30);
            _btnAddFolder.FlatStyle = FlatStyle.Flat;
            _btnAddFolder.FlatAppearance.BorderSize = 0;
            _btnAddFolder.BackColor = purple;
            _btnAddFolder.ForeColor = Color.White;
            _btnAddFolder.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            _btnAddFolder.Click += delegate
            {
                using (FolderBrowserDialog fb = new FolderBrowserDialog())
                {
                    fb.Description = "Select a Movies, TV Shows, or Music folder";
                    if (fb.ShowDialog() == DialogResult.OK && !string.IsNullOrEmpty(fb.SelectedPath))
                    {
                        if (!_lstFolders.Items.Contains(fb.SelectedPath))
                        {
                            _lstFolders.Items.Add(fb.SelectedPath);
                        }
                    }
                }
            };
            this.Controls.Add(_btnAddFolder);

            _btnRemoveFolder = new Button();
            _btnRemoveFolder.Text = "Remove";
            _btnRemoveFolder.Location = new Point(464, y + 38);
            _btnRemoveFolder.Size = new Size(92, 30);
            _btnRemoveFolder.FlatStyle = FlatStyle.Flat;
            _btnRemoveFolder.FlatAppearance.BorderSize = 0;
            _btnRemoveFolder.BackColor = surfaceVar;
            _btnRemoveFolder.ForeColor = textSecondary;
            _btnRemoveFolder.Click += delegate
            {
                if (_lstFolders.SelectedIndex >= 0)
                {
                    _lstFolders.Items.RemoveAt(_lstFolders.SelectedIndex);
                }
            };
            this.Controls.Add(_btnRemoveFolder);

            y += 104;
            Label lblProfileSetup = new Label();
            lblProfileSetup.Text = "Host Profile (syncs automatically to your Android devices)";
            lblProfileSetup.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            lblProfileSetup.ForeColor = cyan;
            lblProfileSetup.BackColor = Color.Transparent;
            lblProfileSetup.Location = new Point(22, y);
            lblProfileSetup.AutoSize = true;
            this.Controls.Add(lblProfileSetup);

            y += 22;
            Panel profilePanel = new Panel();
            profilePanel.Location = new Point(22, y);
            profilePanel.Size = new Size(534, 62);
            profilePanel.BackColor = surface;

            Label lblProfName = new Label();
            lblProfName.Text = "Profile Name";
            lblProfName.ForeColor = textSecondary;
            lblProfName.Font = new Font("Segoe UI", 8.5f);
            lblProfName.Location = new Point(12, 6);
            lblProfName.AutoSize = true;

            _txtProfileName = new TextBox();
            _txtProfileName.Text = !string.IsNullOrEmpty(Environment.UserName) ? Environment.UserName : "Main";
            _txtProfileName.Location = new Point(12, 26);
            _txtProfileName.Size = new Size(216, 26);
            _txtProfileName.BackColor = surfaceVar;
            _txtProfileName.ForeColor = textPrimary;
            _txtProfileName.BorderStyle = BorderStyle.FixedSingle;

            Label lblProfRate = new Label();
            lblProfRate.Text = "Content Limit";
            lblProfRate.ForeColor = textSecondary;
            lblProfRate.Font = new Font("Segoe UI", 8.5f);
            lblProfRate.Location = new Point(242, 6);
            lblProfRate.AutoSize = true;

            _cmbProfileRating = new ComboBox();
            _cmbProfileRating.Location = new Point(242, 25);
            _cmbProfileRating.Size = new Size(106, 26);
            _cmbProfileRating.DropDownStyle = ComboBoxStyle.DropDownList;
            _cmbProfileRating.BackColor = surfaceVar;
            _cmbProfileRating.ForeColor = textPrimary;
            _cmbProfileRating.Items.AddRange(new object[] { "G", "PG", "PG-13", "R", "NC-17" });
            _cmbProfileRating.SelectedItem = "NC-17";

            _chkLimitPg13 = new CheckBox();
            _chkLimitPg13.Text = "Limit to PG-13";
            _chkLimitPg13.Checked = false;
            _chkLimitPg13.Location = new Point(362, 27);
            _chkLimitPg13.AutoSize = true;
            _chkLimitPg13.ForeColor = green;
            _chkLimitPg13.CheckedChanged += delegate
            {
                if (_chkLimitPg13.Checked) _cmbProfileRating.SelectedItem = "PG-13";
            };
            _cmbProfileRating.SelectedIndexChanged += delegate
            {
                string sel = _cmbProfileRating.SelectedItem != null ? _cmbProfileRating.SelectedItem.ToString() : "NC-17";
                if (_chkLimitPg13.Checked && sel != "PG-13") _chkLimitPg13.Checked = false;
            };

            profilePanel.Controls.Add(lblProfName);
            profilePanel.Controls.Add(_txtProfileName);
            profilePanel.Controls.Add(lblProfRate);
            profilePanel.Controls.Add(_cmbProfileRating);
            profilePanel.Controls.Add(_chkLimitPg13);
            this.Controls.Add(profilePanel);

            y += 74;
            Panel optsPanel = new Panel();
            optsPanel.Location = new Point(22, y);
            optsPanel.Size = new Size(534, 96);
            optsPanel.BackColor = surface;
            optsPanel.Padding = new Padding(12);

            _chkShortcuts = new CheckBox();
            _chkShortcuts.Text = "Create Desktop && Start Menu shortcuts";
            _chkShortcuts.Checked = true;
            _chkShortcuts.Location = new Point(14, 10);
            _chkShortcuts.AutoSize = true;
            _chkShortcuts.ForeColor = textPrimary;

            _chkStartup = new CheckBox();
            _chkStartup.Text = "Launch automatically when Windows starts";
            _chkStartup.Checked = true;
            _chkStartup.Location = new Point(14, 38);
            _chkStartup.AutoSize = true;
            _chkStartup.ForeColor = textPrimary;

            _chkFirewall = new CheckBox();
            _chkFirewall.Text = "Allow Wi-Fi streaming && QR discovery in Windows Firewall (TCP 8765 / UDP 8766)";
            _chkFirewall.Checked = true;
            _chkFirewall.Location = new Point(14, 66);
            _chkFirewall.AutoSize = true;
            _chkFirewall.ForeColor = textPrimary;

            optsPanel.Controls.Add(_chkShortcuts);
            optsPanel.Controls.Add(_chkStartup);
            optsPanel.Controls.Add(_chkFirewall);
            this.Controls.Add(optsPanel);

            y += 108;
            _lblProgress = new Label();
            _lblProgress.Text = "Ready - click " + (isUpdate ? "Update & Launch" : "Install & Launch") + " to finish setup in seconds.";
            _lblProgress.Font = new Font("Segoe UI", 9f);
            _lblProgress.ForeColor = textSecondary;
            _lblProgress.BackColor = Color.Transparent;
            _lblProgress.Location = new Point(22, y);
            _lblProgress.Size = new Size(534, 20);
            this.Controls.Add(_lblProgress);

            y += 24;
            _progressBar = new ProgressBar();
            _progressBar.Location = new Point(22, y);
            _progressBar.Size = new Size(534, 14);
            _progressBar.Minimum = 0;
            _progressBar.Maximum = 100;
            _progressBar.Style = ProgressBarStyle.Continuous;
            this.Controls.Add(_progressBar);

            y += 28;
            _btnInstall = new Button();
            _btnInstall.Text = isUpdate ? "Update && Launch" : "Install && Launch";
            _btnInstall.Location = new Point(22, y);
            _btnInstall.Size = new Size(190, 38);
            _btnInstall.FlatStyle = FlatStyle.Flat;
            _btnInstall.FlatAppearance.BorderSize = 0;
            _btnInstall.BackColor = green;
            _btnInstall.ForeColor = bg;
            _btnInstall.Font = new Font("Segoe UI", 10f, FontStyle.Bold);
            _btnInstall.Click += delegate { BeginInstall(); };
            this.Controls.Add(_btnInstall);

            _btnPortable = new Button();
            _btnPortable.Text = "Run Portable";
            _btnPortable.Location = new Point(222, y);
            _btnPortable.Size = new Size(124, 38);
            _btnPortable.FlatStyle = FlatStyle.Flat;
            _btnPortable.FlatAppearance.BorderSize = 0;
            _btnPortable.BackColor = surfaceVar;
            _btnPortable.ForeColor = cyan;
            _btnPortable.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            _btnPortable.Click += delegate
            {
                Action = WizardAction.RunPortable;
                this.DialogResult = DialogResult.Ignore;
                this.Close();
            };
            this.Controls.Add(_btnPortable);

            if (isUpdate)
            {
                _btnUninstall = new Button();
                _btnUninstall.Text = "Uninstall";
                _btnUninstall.Location = new Point(356, y);
                _btnUninstall.Size = new Size(96, 38);
                _btnUninstall.FlatStyle = FlatStyle.Flat;
                _btnUninstall.FlatAppearance.BorderSize = 0;
                _btnUninstall.BackColor = Color.FromArgb(127, 29, 29);
                _btnUninstall.ForeColor = Color.White;
                _btnUninstall.Click += delegate
                {
                    Action = WizardAction.Uninstall;
                    this.DialogResult = DialogResult.Abort;
                    this.Close();
                };
                this.Controls.Add(_btnUninstall);
            }

            _btnCancel = new Button();
            _btnCancel.Text = "Cancel";
            _btnCancel.Location = new Point(464, y);
            _btnCancel.Size = new Size(92, 38);
            _btnCancel.FlatStyle = FlatStyle.Flat;
            _btnCancel.FlatAppearance.BorderSize = 0;
            _btnCancel.BackColor = surfaceVar;
            _btnCancel.ForeColor = textSecondary;
            _btnCancel.Click += delegate
            {
                Action = WizardAction.Cancel;
                this.DialogResult = DialogResult.Cancel;
                this.Close();
            };
            this.Controls.Add(_btnCancel);

            this.AcceptButton = _btnInstall;
            this.CancelButton = _btnCancel;
        }

        private void SetUiEnabled(bool enabled)
        {
            _txtInstallDir.Enabled = enabled;
            _lstFolders.Enabled = enabled;
            if (_txtProfileName != null) _txtProfileName.Enabled = enabled;
            if (_cmbProfileRating != null) _cmbProfileRating.Enabled = enabled;
            if (_chkLimitPg13 != null) _chkLimitPg13.Enabled = enabled;
            _chkShortcuts.Enabled = enabled;
            _chkStartup.Enabled = enabled;
            _chkFirewall.Enabled = enabled;
            _btnInstall.Enabled = enabled;
            _btnPortable.Enabled = enabled;
            _btnCancel.Enabled = enabled;
            _btnBrowse.Enabled = enabled;
            _btnAddFolder.Enabled = enabled;
            _btnRemoveFolder.Enabled = enabled;
            if (_btnUninstall != null) _btnUninstall.Enabled = enabled;
        }

        private void BeginInstall()
        {
            SetUiEnabled(false);

            SetupOptions opts = new SetupOptions();
            opts.InstallDir = _txtInstallDir.Text.Trim();
            opts.InitialFolders = new List<string>();
            foreach (object item in _lstFolders.Items)
            {
                string path = item != null ? item.ToString() : "";
                if (!string.IsNullOrEmpty(path)) opts.InitialFolders.Add(path);
            }
            opts.InitialProfileName = _txtProfileName != null ? _txtProfileName.Text.Trim() : "";
            opts.InitialProfileMaxRating = (_chkLimitPg13 != null && _chkLimitPg13.Checked)
                ? "PG-13"
                : (_cmbProfileRating != null && _cmbProfileRating.SelectedItem != null ? _cmbProfileRating.SelectedItem.ToString() : "NC-17");
            opts.CreateShortcuts = _chkShortcuts.Checked;
            opts.LaunchOnStartup = _chkStartup.Checked;
            opts.ConfigureFirewall = _chkFirewall.Checked;
            opts.LaunchAfterInstall = true;

            Thread worker = new Thread((ThreadStart)delegate
            {
                bool ok = SelfInstaller.PerformInstall(opts, delegate(int pct, string msg)
                {
                    if (!this.IsDisposed && this.IsHandleCreated)
                    {
                        this.BeginInvoke((System.Action)delegate
                        {
                            _progressBar.Value = Math.Max(0, Math.Min(100, pct));
                            _lblProgress.Text = msg;
                            _lblProgress.ForeColor = Color.FromArgb(0, 229, 255);
                        });
                    }
                });

                if (!this.IsDisposed && this.IsHandleCreated)
                {
                    this.BeginInvoke((System.Action)delegate
                    {
                        if (ok)
                        {
                            Action = WizardAction.Install;
                            this.DialogResult = DialogResult.OK;
                            this.Close();
                        }
                        else
                        {
                            SetUiEnabled(true);
                            _progressBar.Value = 0;
                            _lblProgress.Text = "Installation did not complete. Check folder permissions and retry.";
                            _lblProgress.ForeColor = Color.FromArgb(248, 113, 113);
                        }
                    });
                }
            });
            worker.IsBackground = true;
            worker.Start();
        }
    }

    internal sealed class UninstallForm : Form
    {
        private CheckBox _chkPurge;
        public bool PurgeSettings { get { return _chkPurge != null && _chkPurge.Checked; } }

        public UninstallForm()
        {
            Color bg = Color.FromArgb(8, 12, 21);
            Color surfaceVar = Color.FromArgb(24, 34, 56);
            Color textPrimary = Color.FromArgb(241, 245, 249);
            Color textSecondary = Color.FromArgb(148, 163, 184);

            this.Text = "Uninstall LootStream Host";
            this.Size = new Size(440, 230);
            this.FormBorderStyle = FormBorderStyle.FixedDialog;
            this.MaximizeBox = false;
            this.MinimizeBox = false;
            this.StartPosition = FormStartPosition.CenterScreen;
            this.BackColor = bg;
            this.ForeColor = textPrimary;
            this.Font = new Font("Segoe UI", 9.5f);
            this.DoubleBuffered = true;
            this.Paint += delegate(object s, PaintEventArgs pe)
            {
                CyberUiAssets.PaintAuroraBackground(pe.Graphics, this.ClientRectangle);
            };
            Icon uninstIcon = CyberUiAssets.CreateLootStreamIcon();
            if (uninstIcon != null) try { this.Icon = uninstIcon; } catch { }

            Label lblTitle = new Label();
            lblTitle.Text = "Uninstall LootStream Host?";
            lblTitle.Font = new Font("Segoe UI", 13f, FontStyle.Bold);
            lblTitle.ForeColor = Color.FromArgb(0, 229, 255);
            lblTitle.BackColor = Color.Transparent;
            lblTitle.Location = new Point(22, 18);
            lblTitle.AutoSize = true;
            this.Controls.Add(lblTitle);

            Label lblBody = new Label();
            lblBody.Text = "Removes LootStream Host application files, shortcuts, and startup registration.\nYour movie, show, and music files are never modified.";
            lblBody.ForeColor = textSecondary;
            lblBody.BackColor = Color.Transparent;
            lblBody.Location = new Point(22, 50);
            lblBody.Size = new Size(384, 38);
            this.Controls.Add(lblBody);

            _chkPurge = new CheckBox();
            _chkPurge.Text = "Also delete saved settings, shared folder list && watch history";
            _chkPurge.Location = new Point(22, 98);
            _chkPurge.AutoSize = true;
            _chkPurge.ForeColor = textPrimary;
            _chkPurge.BackColor = Color.Transparent;
            this.Controls.Add(_chkPurge);

            Button btnConfirm = new Button();
            btnConfirm.Text = "Uninstall";
            btnConfirm.Location = new Point(196, 138);
            btnConfirm.Size = new Size(105, 34);
            btnConfirm.FlatStyle = FlatStyle.Flat;
            btnConfirm.FlatAppearance.BorderSize = 0;
            btnConfirm.BackColor = Color.FromArgb(220, 38, 38);
            btnConfirm.ForeColor = Color.White;
            btnConfirm.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            btnConfirm.Click += delegate { this.DialogResult = DialogResult.Yes; this.Close(); };
            this.Controls.Add(btnConfirm);

            Button btnCancel = new Button();
            btnCancel.Text = "Cancel";
            btnCancel.Location = new Point(311, 138);
            btnCancel.Size = new Size(95, 34);
            btnCancel.FlatStyle = FlatStyle.Flat;
            btnCancel.FlatAppearance.BorderSize = 0;
            btnCancel.BackColor = surfaceVar;
            btnCancel.ForeColor = textPrimary;
            btnCancel.Click += delegate { this.DialogResult = DialogResult.Cancel; this.Close(); };
            this.Controls.Add(btnCancel);

            this.CancelButton = btnCancel;
        }
    }

    internal class DoubleBufferedPanel : Panel
    {
        public DoubleBufferedPanel()
        {
            this.DoubleBuffered = true;
            this.ResizeRedraw = true;
        }
    }

    internal sealed class AuroraPanel : DoubleBufferedPanel
    {
        protected override void OnPaintBackground(PaintEventArgs e)
        {
            CyberUiAssets.PaintAuroraBackground(e.Graphics, this.ClientRectangle);
        }
    }

    internal sealed class AuroraFlowLayoutPanel : FlowLayoutPanel
    {
        public AuroraFlowLayoutPanel()
        {
            this.DoubleBuffered = true;
            this.ResizeRedraw = true;
            this.Scroll += delegate { this.Invalidate(); };
        }

        protected override void OnMouseWheel(MouseEventArgs e)
        {
            base.OnMouseWheel(e);
            this.Invalidate();
        }

        protected override void OnPaintBackground(PaintEventArgs e)
        {
            CyberUiAssets.PaintAuroraBackground(e.Graphics, this.ClientRectangle);
        }
    }

    internal static class CyberShape
    {
        public static GraphicsPath CreateRoundedRect(Rectangle bounds, int radius)
        {
            GraphicsPath path = new GraphicsPath();
            if (bounds.Width <= 0 || bounds.Height <= 0)
            {
                return path;
            }
            int d = Math.Max(2, Math.Min(radius * 2, Math.Min(bounds.Width, bounds.Height)));
            Rectangle arc = new Rectangle(bounds.X, bounds.Y, d, d);
            path.AddArc(arc, 180, 90);
            arc.X = bounds.Right - d;
            path.AddArc(arc, 270, 90);
            arc.Y = bounds.Bottom - d;
            path.AddArc(arc, 0, 90);
            arc.X = bounds.X;
            path.AddArc(arc, 90, 90);
            path.CloseFigure();
            return path;
        }

        public static void UpdateRoundedRegion(Control ctrl, int radius)
        {
            if (ctrl == null || ctrl.IsDisposed || ctrl.Width < 4 || ctrl.Height < 4) return;
            try
            {
                Region oldRegion = ctrl.Region;
                using (GraphicsPath path = CreateRoundedRect(new Rectangle(0, 0, ctrl.Width, ctrl.Height), radius))
                {
                    ctrl.Region = new Region(path);
                }
                if (oldRegion != null) oldRegion.Dispose();
            }
            catch { }
        }
    }

    internal class RoundedPanel : Panel
    {
        public int CornerRadius { get; set; }
        public Color BorderColor { get; set; }
        public int BorderWidth { get; set; }
        public bool ClipToRoundedRegion { get; set; }
        public Color GradientTopColor { get; set; }
        public Color GradientBottomColor { get; set; }
        public Color TopAccentColor { get; set; }
        public int TopAccentHeight { get; set; }
        public Color LeftAccentColor { get; set; }
        public int LeftAccentWidth { get; set; }

        public RoundedPanel()
        {
            CornerRadius = 14;
            BorderColor = Color.FromArgb(34, 48, 77);
            BorderWidth = 1;
            ClipToRoundedRegion = false;
            GradientTopColor = Color.Transparent;
            GradientBottomColor = Color.Transparent;
            TopAccentColor = Color.Transparent;
            TopAccentHeight = 0;
            LeftAccentColor = Color.Transparent;
            LeftAccentWidth = 0;
            this.DoubleBuffered = true;
            this.ResizeRedraw = true;
        }

        protected override void OnSizeChanged(EventArgs e)
        {
            base.OnSizeChanged(e);
            if (ClipToRoundedRegion) CyberShape.UpdateRoundedRegion(this, CornerRadius);
        }

        protected override void OnPaintBackground(PaintEventArgs e)
        {
            if (this.Parent is AuroraPanel || this.Parent is AuroraFlowLayoutPanel)
            {
                GraphicsState bgState = e.Graphics.Save();
                e.Graphics.TranslateTransform(-this.Left, -this.Top);
                CyberUiAssets.PaintAuroraBackground(e.Graphics, this.Parent.ClientRectangle);
                e.Graphics.Restore(bgState);
            }
            else
            {
                Color parentBg = this.Parent != null ? this.Parent.BackColor : Color.FromArgb(8, 12, 21);
                if (parentBg == Color.Transparent) parentBg = Color.FromArgb(11, 16, 28);
                using (SolidBrush outerBrush = new SolidBrush(parentBg))
                {
                    e.Graphics.FillRectangle(outerBrush, this.ClientRectangle);
                }
            }
            if (this.Width < 4 || this.Height < 4) return;
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            Rectangle rect = new Rectangle(0, 0, this.Width - 1, this.Height - 1);
            using (GraphicsPath path = CyberShape.CreateRoundedRect(rect, CornerRadius))
            {
                if (GradientTopColor != Color.Transparent && GradientBottomColor != Color.Transparent)
                {
                    using (LinearGradientBrush grad = new LinearGradientBrush(rect, GradientTopColor, GradientBottomColor, LinearGradientMode.Vertical))
                    {
                        e.Graphics.FillPath(grad, path);
                    }
                }
                else
                {
                    using (SolidBrush fillBrush = new SolidBrush(this.BackColor))
                    {
                        e.Graphics.FillPath(fillBrush, path);
                    }
                }

                if (TopAccentColor != Color.Transparent && TopAccentHeight > 0)
                {
                    GraphicsState saved = e.Graphics.Save();
                    e.Graphics.SetClip(path);
                    using (SolidBrush accentBr = new SolidBrush(TopAccentColor))
                    {
                        e.Graphics.FillRectangle(accentBr, 0, 0, this.Width, TopAccentHeight);
                    }
                    e.Graphics.Restore(saved);
                }

                if (LeftAccentColor != Color.Transparent && LeftAccentWidth > 0)
                {
                    GraphicsState savedL = e.Graphics.Save();
                    e.Graphics.SetClip(path);
                    using (SolidBrush leftBr = new SolidBrush(LeftAccentColor))
                    {
                        e.Graphics.FillRectangle(leftBr, 0, 0, LeftAccentWidth, this.Height);
                    }
                    e.Graphics.Restore(savedL);
                }

                if (BorderWidth > 0 && BorderColor != Color.Transparent)
                {
                    using (Pen borderPen = new Pen(BorderColor, (float)BorderWidth))
                    {
                        e.Graphics.DrawPath(borderPen, path);
                    }
                }
            }
        }
    }

    internal class CyberPillButton : Button
    {
        private bool _isHovered;

        public int CornerRadius { get; set; }
        public Color PillBorderColor { get; set; }
        public bool LeftAlignedText { get; set; }
        public Color GradientStartColor { get; set; }
        public Color GradientEndColor { get; set; }
        public float BorderThickness { get; set; }
        public string LeftGlyph { get; set; }
        public Color LeftIndicatorColor { get; set; }

        public CyberPillButton()
        {
            CornerRadius = 12;
            PillBorderColor = Color.Transparent;
            LeftAlignedText = false;
            GradientStartColor = Color.Transparent;
            GradientEndColor = Color.Transparent;
            BorderThickness = 1.0f;
            LeftGlyph = "";
            LeftIndicatorColor = Color.Transparent;
            this.FlatStyle = FlatStyle.Flat;
            this.FlatAppearance.BorderSize = 0;
            this.Cursor = Cursors.Hand;
            this.SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer, true);
        }

        private static Color BrightenColor(Color c, int delta)
        {
            return Color.FromArgb(
                c.A,
                Math.Min(255, c.R + delta),
                Math.Min(255, c.G + delta),
                Math.Min(255, c.B + delta)
            );
        }

        protected override void OnMouseEnter(EventArgs e)
        {
            _isHovered = true;
            base.OnMouseEnter(e);
            this.Invalidate();
        }

        protected override void OnMouseLeave(EventArgs e)
        {
            _isHovered = false;
            base.OnMouseLeave(e);
            this.Invalidate();
        }

        protected override void OnSizeChanged(EventArgs e)
        {
            base.OnSizeChanged(e);
            CyberShape.UpdateRoundedRegion(this, CornerRadius);
        }

        protected override void OnPaint(PaintEventArgs pevent)
        {
            Graphics g = pevent.Graphics;
            if (this.Parent is AuroraPanel || this.Parent is AuroraFlowLayoutPanel)
            {
                GraphicsState bgState = g.Save();
                g.TranslateTransform(-this.Left, -this.Top);
                CyberUiAssets.PaintAuroraBackground(g, this.Parent.ClientRectangle);
                g.Restore(bgState);
            }
            else
            {
                Color parentBg = this.Parent != null ? this.Parent.BackColor : Color.FromArgb(11, 16, 28);
                if (parentBg == Color.Transparent) parentBg = Color.FromArgb(11, 16, 28);
                using (SolidBrush parentBr = new SolidBrush(parentBg))
                {
                    g.FillRectangle(parentBr, this.ClientRectangle);
                }
            }
            g.SmoothingMode = SmoothingMode.AntiAlias;

            Rectangle rect = new Rectangle(0, 0, Math.Max(2, this.Width - 1), Math.Max(2, this.Height - 1));
            using (GraphicsPath path = CyberShape.CreateRoundedRect(rect, CornerRadius))
            {
                if (GradientStartColor != Color.Transparent && GradientStartColor != Color.Empty &&
                    GradientEndColor != Color.Transparent && GradientEndColor != Color.Empty)
                {
                    Color gStart = (_isHovered && this.Enabled) ? BrightenColor(GradientStartColor, 18) : GradientStartColor;
                    Color gEnd = (_isHovered && this.Enabled) ? BrightenColor(GradientEndColor, 18) : GradientEndColor;
                    using (LinearGradientBrush grad = new LinearGradientBrush(rect, gStart, gEnd, LinearGradientMode.Horizontal))
                    {
                        g.FillPath(grad, path);
                    }
                }
                else
                {
                    Color fill = this.BackColor;
                    if (_isHovered && this.Enabled)
                    {
                        fill = BrightenColor(fill, 14);
                    }
                    using (SolidBrush br = new SolidBrush(fill))
                    {
                        g.FillPath(br, path);
                    }
                }

                if (LeftIndicatorColor != Color.Transparent && LeftIndicatorColor != Color.Empty)
                {
                    GraphicsState savedInd = g.Save();
                    g.SetClip(path);
                    using (SolidBrush indBr = new SolidBrush(LeftIndicatorColor))
                    {
                        g.FillRectangle(indBr, 0, 6, 3, Math.Max(4, this.Height - 12));
                    }
                    g.Restore(savedInd);
                }

                if (PillBorderColor != Color.Transparent && PillBorderColor != Color.Empty)
                {
                    float w = (_isHovered && this.Enabled) ? Math.Max(1.4f, BorderThickness) : BorderThickness;
                    Color bc = (_isHovered && this.Enabled) ? BrightenColor(PillBorderColor, 26) : PillBorderColor;
                    using (Pen pen = new Pen(bc, w))
                    {
                        g.DrawPath(pen, path);
                    }
                }
                else if (_isHovered && this.Enabled)
                {
                    using (Pen hoverPen = new Pen(Color.FromArgb(72, 0, 216, 255), 1.0f))
                    {
                        g.DrawPath(hoverPen, path);
                    }
                }
            }

            bool hasGlyph = !string.IsNullOrEmpty(LeftGlyph);
            TextFormatFlags flags = TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.SingleLine;
            Rectangle textRect = this.ClientRectangle;
            if (LeftAlignedText)
            {
                flags |= TextFormatFlags.Left;
                if (hasGlyph)
                {
                    float gs = 15f;
                    float gy = (this.Height - gs) / 2f;
                    CyberUiAssets.DrawVectorGlyph(g, LeftGlyph, new RectangleF(14f, gy, gs, gs), this.ForeColor);
                    textRect = new Rectangle(37, 0, Math.Max(10, this.Width - 45), this.Height);
                }
                else
                {
                    textRect = new Rectangle(14, 0, Math.Max(10, this.Width - 22), this.Height);
                }
            }
            else
            {
                if (hasGlyph)
                {
                    Size measured = TextRenderer.MeasureText(this.Text ?? "", this.Font);
                    float gs = 13f;
                    float totalW = gs + 6f + measured.Width;
                    float startX = Math.Max(8f, (this.Width - totalW) / 2f);
                    float gy = (this.Height - gs) / 2f;
                    CyberUiAssets.DrawVectorGlyph(g, LeftGlyph, new RectangleF(startX, gy, gs, gs), this.ForeColor);
                    flags |= TextFormatFlags.Left;
                    textRect = new Rectangle((int)(startX + gs + 5f), 0, Math.Max(10, this.Width - (int)(startX + gs + 9f)), this.Height);
                }
                else
                {
                    flags |= TextFormatFlags.HorizontalCenter;
                }
            }
            TextRenderer.DrawText(g, (this.Text ?? "").TrimStart(), this.Font, textRect, this.ForeColor, flags);
        }
    }

    internal sealed class CinemaSlider : Control
    {
        private int _minimum = 0;
        private int _maximum = 100;
        private int _value = 0;
        private bool _isDragging = false;
        private bool _isHovered = false;

        public int Minimum
        {
            get { return _minimum; }
            set { _minimum = value; if (_maximum < _minimum) _maximum = _minimum; if (_value < _minimum) _value = _minimum; Invalidate(); }
        }

        public int Maximum
        {
            get { return _maximum; }
            set { _maximum = Math.Max(_minimum + 1, value); if (_value > _maximum) _value = _maximum; Invalidate(); }
        }

        public int Value
        {
            get { return _value; }
            set
            {
                int clamped = Math.Max(_minimum, Math.Min(_maximum, value));
                if (_value != clamped)
                {
                    _value = clamped;
                    Invalidate();
                }
            }
        }

        public Color TrackBackColor { get; set; }
        public Color FillStartColor { get; set; }
        public Color FillEndColor { get; set; }
        public Color ThumbColor { get; set; }

        public event EventHandler Scroll;

        public CinemaSlider()
        {
            TrackBackColor = Color.FromArgb(30, 41, 64);
            FillStartColor = Color.FromArgb(0, 216, 255);
            FillEndColor = Color.FromArgb(16, 245, 158);
            ThumbColor = Color.FromArgb(241, 245, 249);
            this.Cursor = Cursors.Hand;
            this.SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true);
        }

        private void UpdateValueFromPoint(int mouseX, bool raiseScroll)
        {
            int pad = 9;
            int trackW = Math.Max(10, this.Width - pad * 2);
            double ratio = (double)(mouseX - pad) / (double)trackW;
            ratio = Math.Max(0.0, Math.Min(1.0, ratio));
            int nextVal = _minimum + (int)Math.Round(ratio * (_maximum - _minimum));
            if (nextVal != _value)
            {
                _value = nextVal;
                Invalidate();
            }
            if (raiseScroll && Scroll != null)
            {
                Scroll(this, EventArgs.Empty);
            }
        }

        protected override void OnMouseEnter(EventArgs e)
        {
            _isHovered = true;
            base.OnMouseEnter(e);
            Invalidate();
        }

        protected override void OnMouseLeave(EventArgs e)
        {
            _isHovered = false;
            base.OnMouseLeave(e);
            Invalidate();
        }

        protected override void OnMouseDown(MouseEventArgs e)
        {
            if (e.Button == MouseButtons.Left)
            {
                _isDragging = true;
                this.Capture = true;
                UpdateValueFromPoint(e.X, true);
            }
            base.OnMouseDown(e);
        }

        protected override void OnMouseMove(MouseEventArgs e)
        {
            if (_isDragging)
            {
                UpdateValueFromPoint(e.X, true);
            }
            base.OnMouseMove(e);
        }

        protected override void OnMouseUp(MouseEventArgs e)
        {
            if (_isDragging)
            {
                _isDragging = false;
                this.Capture = false;
                UpdateValueFromPoint(e.X, true);
            }
            base.OnMouseUp(e);
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics;
            Color bg = this.Parent != null ? this.Parent.BackColor : Color.FromArgb(11, 16, 28);
            if (bg == Color.Transparent) bg = Color.FromArgb(11, 16, 28);
            using (SolidBrush bgBr = new SolidBrush(bg))
            {
                g.FillRectangle(bgBr, this.ClientRectangle);
            }
            g.SmoothingMode = SmoothingMode.AntiAlias;

            int pad = 9;
            int trackH = (_isHovered || _isDragging) ? 6 : 5;
            int cy = this.Height / 2;
            int trackW = Math.Max(10, this.Width - pad * 2);
            Rectangle trackRect = new Rectangle(pad, cy - trackH / 2, trackW, trackH);

            using (GraphicsPath bgPath = CyberShape.CreateRoundedRect(trackRect, trackH / 2))
            using (SolidBrush trackBr = new SolidBrush(TrackBackColor))
            {
                g.FillPath(trackBr, bgPath);
            }

            double ratio = _maximum > _minimum ? (double)(_value - _minimum) / (double)(_maximum - _minimum) : 0.0;
            ratio = Math.Max(0.0, Math.Min(1.0, ratio));
            int fillW = (int)Math.Round(trackW * ratio);
            if (fillW >= 3)
            {
                Rectangle fillRect = new Rectangle(pad, cy - trackH / 2, fillW, trackH);
                using (GraphicsPath fillPath = CyberShape.CreateRoundedRect(fillRect, trackH / 2))
                using (LinearGradientBrush fillBr = new LinearGradientBrush(
                    new Rectangle(pad, cy - trackH / 2, Math.Max(8, trackW), trackH),
                    FillStartColor,
                    FillEndColor,
                    LinearGradientMode.Horizontal))
                {
                    g.FillPath(fillBr, fillPath);
                }
            }

            float thumbR = (_isHovered || _isDragging) ? 7.0f : 5.0f;
            float thumbX = pad + fillW;
            if (_isHovered || _isDragging)
            {
                using (SolidBrush haloBr = new SolidBrush(Color.FromArgb(64, FillStartColor)))
                {
                    g.FillEllipse(haloBr, thumbX - thumbR - 3f, cy - thumbR - 3f, (thumbR + 3f) * 2f, (thumbR + 3f) * 2f);
                }
            }
            using (SolidBrush thumbBr = new SolidBrush(ThumbColor))
            {
                g.FillEllipse(thumbBr, thumbX - thumbR, cy - thumbR, thumbR * 2f, thumbR * 2f);
            }
        }
    }

    internal sealed class CinemaPosterCanvas : Control
    {
        private Image _coverImg;
        private bool _isHovered;

        public Color AccentColor { get; set; }
        public string CategoryKind { get; set; }
        public string BadgeTopLeft { get; set; }
        public Color BadgeTopLeftColor { get; set; }
        public string BadgeTopRight { get; set; }
        public Color BadgeTopRightBack { get; set; }
        public Color BadgeTopRightFore { get; set; }
        public bool IsWatchedDot { get; set; }
        public bool IsFavoriteBadge { get; set; }
        public double ProgressRatio { get; set; }
        public string FallbackSubLabel { get; set; }

        public CinemaPosterCanvas()
        {
            AccentColor = Color.FromArgb(0, 216, 255);
            CategoryKind = "movie";
            BadgeTopLeft = "";
            BadgeTopLeftColor = Color.FromArgb(251, 191, 36);
            BadgeTopRight = "";
            BadgeTopRightBack = Color.FromArgb(20, 28, 48);
            BadgeTopRightFore = Color.FromArgb(241, 245, 249);
            IsWatchedDot = false;
            IsFavoriteBadge = false;
            ProgressRatio = 0.0;
            FallbackSubLabel = "";
            this.Cursor = Cursors.Hand;
            this.SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true);
        }

        public void SetSourceImage(Image img)
        {
            if (img == null || this.IsDisposed) return;
            int tw = Math.Max(160, this.Width > 20 ? this.Width : 196);
            int th = Math.Max(160, this.Height > 20 ? this.Height : 252);
            Image cropped = CyberUiAssets.CreateCoverBitmap(img, tw, th);
            if (_coverImg != null)
            {
                try { _coverImg.Dispose(); } catch { }
            }
            _coverImg = cropped;
            Invalidate();
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing && _coverImg != null)
            {
                try { _coverImg.Dispose(); } catch { }
                _coverImg = null;
            }
            base.Dispose(disposing);
        }

        protected override void OnMouseEnter(EventArgs e)
        {
            _isHovered = true;
            base.OnMouseEnter(e);
            Invalidate();
        }

        protected override void OnMouseLeave(EventArgs e)
        {
            _isHovered = false;
            base.OnMouseLeave(e);
            Invalidate();
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics;
            g.SmoothingMode = SmoothingMode.AntiAlias;
            g.InterpolationMode = InterpolationMode.HighQualityBicubic;

            Color outerBg = this.Parent != null ? this.Parent.BackColor : Color.FromArgb(17, 24, 41);
            if (outerBg == Color.Transparent) outerBg = Color.FromArgb(17, 24, 41);
            using (SolidBrush ob = new SolidBrush(outerBg))
            {
                g.FillRectangle(ob, this.ClientRectangle);
            }

            Rectangle rect = new Rectangle(0, 0, Math.Max(4, this.Width - 1), Math.Max(4, this.Height - 1));
            using (GraphicsPath clipPath = CyberShape.CreateRoundedRect(rect, 12))
            {
                GraphicsState saved = g.Save();
                g.SetClip(clipPath);

                if (_coverImg != null)
                {
                    g.DrawImage(_coverImg, new Rectangle(0, 0, this.Width, this.Height));
                }
                else
                {
                    using (LinearGradientBrush fb = new LinearGradientBrush(
                        rect,
                        Color.FromArgb(19, 28, 50),
                        Color.FromArgb(11, 16, 28),
                        LinearGradientMode.ForwardDiagonal))
                    {
                        g.FillRectangle(fb, rect);
                    }
                    CyberUiAssets.PaintRadialGlowPublic(g, this.Width * 0.5f, this.Height * 0.42f, this.Width * 0.55f, Color.FromArgb(34, AccentColor));
                    float gs = Math.Min(42f, this.Width * 0.24f);
                    CyberUiAssets.DrawVectorGlyph(
                        g,
                        CategoryKind,
                        new RectangleF((this.Width - gs) / 2f, (this.Height - gs) / 2f - 8f, gs, gs),
                        Color.FromArgb(190, AccentColor)
                    );
                    if (!string.IsNullOrEmpty(FallbackSubLabel))
                    {
                        using (Font subF = new Font("Segoe UI", 7.5f, FontStyle.Bold))
                        {
                            TextRenderer.DrawText(
                                g,
                                FallbackSubLabel,
                                subF,
                                new Rectangle(8, (int)((this.Height + gs) / 2f), Math.Max(20, this.Width - 16), 20),
                                Color.FromArgb(148, 163, 184),
                                TextFormatFlags.HorizontalCenter | TextFormatFlags.Top | TextFormatFlags.EndEllipsis
                            );
                        }
                    }
                }

                // Bottom studio scrim for badge readability and depth
                int scrimH = Math.Min(68, this.Height / 2);
                Rectangle scrimRect = new Rectangle(0, this.Height - scrimH, this.Width, scrimH);
                using (LinearGradientBrush scrimBr = new LinearGradientBrush(
                    scrimRect,
                    Color.FromArgb(0, 8, 12, 21),
                    Color.FromArgb(205, 8, 12, 21),
                    LinearGradientMode.Vertical))
                {
                    g.FillRectangle(scrimBr, scrimRect);
                }

                // Hover overlay + circular center play button
                if (_isHovered)
                {
                    using (SolidBrush hOv = new SolidBrush(Color.FromArgb(95, 8, 12, 21)))
                    {
                        g.FillRectangle(hOv, rect);
                    }
                    float pr = 22f;
                    float cx = this.Width / 2f;
                    float cy = this.Height / 2f;
                    using (SolidBrush circleBr = new SolidBrush(Color.FromArgb(235, AccentColor)))
                    {
                        g.FillEllipse(circleBr, cx - pr, cy - pr, pr * 2f, pr * 2f);
                    }
                    CyberUiAssets.DrawVectorGlyph(
                        g,
                        "play",
                        new RectangleF(cx - 8f, cy - 9f, 18f, 18f),
                        Color.FromArgb(8, 12, 21)
                    );
                }

                // Top-left rating or favorite badge
                if (!string.IsNullOrEmpty(BadgeTopLeft))
                {
                    Size bSz = TextRenderer.MeasureText(BadgeTopLeft, this.Font);
                    RectangleF pillR = new RectangleF(8f, 8f, Math.Min(this.Width - 62, bSz.Width + 20), 20f);
                    using (GraphicsPath bp = CyberShape.CreateRoundedRect(Rectangle.Round(pillR), 9))
                    using (SolidBrush bBg = new SolidBrush(Color.FromArgb(196, 10, 15, 28)))
                    {
                        g.FillPath(bBg, bp);
                    }
                    CyberUiAssets.DrawVectorGlyph(g, "star", new RectangleF(13f, 13f, 10f, 10f), BadgeTopLeftColor);
                    using (Font bf = new Font("Segoe UI", 7.5f, FontStyle.Bold))
                    {
                        TextRenderer.DrawText(
                            g,
                            BadgeTopLeft,
                            bf,
                            new Rectangle(24, 9, (int)pillR.Width - 16, 18),
                            Color.FromArgb(241, 245, 249),
                            TextFormatFlags.VerticalCenter | TextFormatFlags.Left
                        );
                    }
                }
                else if (IsFavoriteBadge)
                {
                    using (SolidBrush favBg = new SolidBrush(Color.FromArgb(196, 10, 15, 28)))
                    {
                        g.FillEllipse(favBg, 8f, 8f, 22f, 22f);
                    }
                    CyberUiAssets.DrawVectorGlyph(g, "heart", new RectangleF(13f, 13f, 12f, 12f), Color.FromArgb(251, 113, 133));
                }

                // Top-right watched checkmark dot or codec/season pill
                if (IsWatchedDot)
                {
                    float wx = this.Width - 28f;
                    using (SolidBrush wBr = new SolidBrush(Color.FromArgb(225, 16, 245, 158)))
                    {
                        g.FillEllipse(wBr, wx, 8f, 20f, 20f);
                    }
                    CyberUiAssets.DrawVectorGlyph(g, "check", new RectangleF(wx + 4f, 12f, 12f, 12f), Color.FromArgb(8, 12, 21));
                }
                else if (!string.IsNullOrEmpty(BadgeTopRight))
                {
                    using (Font rf = new Font("Consolas", 7.2f, FontStyle.Bold))
                    {
                        Size rSz = TextRenderer.MeasureText(BadgeTopRight, rf);
                        int rw = Math.Min(82, rSz.Width + 10);
                        Rectangle pillRect = new Rectangle(this.Width - rw - 8, 8, rw, 19);
                        using (GraphicsPath rp = CyberShape.CreateRoundedRect(pillRect, 8))
                        using (SolidBrush rb = new SolidBrush(BadgeTopRightBack))
                        {
                            g.FillPath(rb, rp);
                        }
                        TextRenderer.DrawText(g, BadgeTopRight, rf, pillRect, BadgeTopRightFore, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
                    }
                }

                // Progress bar across bottom
                if (ProgressRatio > 0.01)
                {
                    double pClamped = Math.Min(1.0, Math.Max(0.0, ProgressRatio));
                    using (SolidBrush pbBg = new SolidBrush(Color.FromArgb(140, 15, 23, 42)))
                    {
                        g.FillRectangle(pbBg, 0, this.Height - 4, this.Width, 4);
                    }
                    int pw = Math.Max(6, (int)Math.Round(this.Width * pClamped));
                    using (LinearGradientBrush pbFill = new LinearGradientBrush(
                        new Rectangle(0, this.Height - 4, Math.Max(8, this.Width), 4),
                        Color.FromArgb(0, 216, 255),
                        Color.FromArgb(16, 245, 158),
                        LinearGradientMode.Horizontal))
                    {
                        g.FillRectangle(pbFill, 0, this.Height - 4, pw, 4);
                    }
                }

                g.Restore(saved);

                Color borderC = _isHovered ? AccentColor : Color.FromArgb(34, 48, 77);
                using (Pen bp = new Pen(borderC, _isHovered ? 1.5f : 1.0f))
                {
                    g.DrawPath(bp, clipPath);
                }
            }
        }
    }

    internal static class CyberUiAssets
    {
        public static void PaintAuroraBackground(Graphics g, Rectangle bounds)
        {
            if (g == null || bounds.Width < 4 || bounds.Height < 4) return;
            SmoothingMode prevMode = g.SmoothingMode;
            g.SmoothingMode = SmoothingMode.HighSpeed;

            using (LinearGradientBrush baseGrad = new LinearGradientBrush(
                bounds,
                Color.FromArgb(10, 15, 27),
                Color.FromArgb(7, 10, 18),
                LinearGradientMode.Vertical))
            {
                g.FillRectangle(baseGrad, bounds);
            }

            PaintRadialGlowPublic(g, bounds.X + bounds.Width * 0.86f, bounds.Y + bounds.Height * 0.08f, Math.Max(bounds.Width, bounds.Height) * 0.50f, Color.FromArgb(24, 0, 216, 255));
            PaintRadialGlowPublic(g, bounds.X + bounds.Width * 0.10f, bounds.Y + bounds.Height * 0.88f, Math.Max(bounds.Width, bounds.Height) * 0.52f, Color.FromArgb(20, 167, 139, 250));
            PaintRadialGlowPublic(g, bounds.X + bounds.Width * 0.52f, bounds.Y + bounds.Height * 0.36f, Math.Max(bounds.Width, bounds.Height) * 0.40f, Color.FromArgb(10, 16, 245, 158));

            g.SmoothingMode = prevMode;
        }

        public static void PaintRadialGlowPublic(Graphics g, float cx, float cy, float radius, Color centerColor)
        {
            if (radius < 12f) return;
            using (GraphicsPath gp = new GraphicsPath())
            {
                gp.AddEllipse(cx - radius, cy - radius, radius * 2f, radius * 2f);
                using (PathGradientBrush pgb = new PathGradientBrush(gp))
                {
                    pgb.CenterPoint = new PointF(cx, cy);
                    pgb.CenterColor = centerColor;
                    pgb.SurroundColors = new Color[] { Color.Transparent };
                    g.FillEllipse(pgb, cx - radius, cy - radius, radius * 2f, radius * 2f);
                }
            }
        }

        public static Image CreateCoverBitmap(Image src, int targetW, int targetH)
        {
            if (src == null || targetW < 8 || targetH < 8) return null;
            try
            {
                Bitmap bmp = new Bitmap(targetW, targetH);
                using (Graphics g = Graphics.FromImage(bmp))
                {
                    g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                    g.SmoothingMode = SmoothingMode.AntiAlias;
                    g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                    double srcRatio = (double)src.Width / Math.Max(1.0, (double)src.Height);
                    double dstRatio = (double)targetW / (double)targetH;
                    int cropX = 0;
                    int cropY = 0;
                    int cropW = src.Width;
                    int cropH = src.Height;
                    if (srcRatio > dstRatio)
                    {
                        cropW = Math.Max(1, (int)Math.Round(src.Height * dstRatio));
                        cropX = Math.Max(0, (src.Width - cropW) / 2);
                    }
                    else
                    {
                        cropH = Math.Max(1, (int)Math.Round(src.Width / dstRatio));
                        cropY = Math.Max(0, (src.Height - cropH) / 4);
                    }
                    g.DrawImage(src, new Rectangle(0, 0, targetW, targetH), new Rectangle(cropX, cropY, cropW, cropH), GraphicsUnit.Pixel);
                }
                return bmp;
            }
            catch
            {
                return null;
            }
        }

        public static void DrawVectorGlyph(Graphics g, string kind, RectangleF rect, Color color)
        {
            if (g == null || rect.Width < 4f || rect.Height < 4f) return;
            SmoothingMode prev = g.SmoothingMode;
            g.SmoothingMode = SmoothingMode.AntiAlias;
            float x = rect.X;
            float y = rect.Y;
            float w = rect.Width;
            float h = rect.Height;
            float strokeW = Math.Max(1.4f, w * 0.11f);
            string k = (kind ?? "").ToLowerInvariant();

            using (Pen pen = new Pen(color, strokeW))
            using (SolidBrush brush = new SolidBrush(color))
            {
                pen.StartCap = LineCap.Round;
                pen.EndCap = LineCap.Round;
                pen.LineJoin = LineJoin.Round;

                if (k == "play")
                {
                    PointF[] tri = new PointF[]
                    {
                        new PointF(x + w * 0.22f, y + h * 0.14f),
                        new PointF(x + w * 0.88f, y + h * 0.50f),
                        new PointF(x + w * 0.22f, y + h * 0.86f)
                    };
                    g.FillPolygon(brush, tri);
                }
                else if (k == "home")
                {
                    PointF[] roof = new PointF[]
                    {
                        new PointF(x + w * 0.12f, y + h * 0.46f),
                        new PointF(x + w * 0.50f, y + h * 0.14f),
                        new PointF(x + w * 0.88f, y + h * 0.46f)
                    };
                    g.DrawLines(pen, roof);
                    g.DrawLine(pen, x + w * 0.22f, y + h * 0.42f, x + w * 0.22f, y + h * 0.86f);
                    g.DrawLine(pen, x + w * 0.78f, y + h * 0.42f, x + w * 0.78f, y + h * 0.86f);
                    g.DrawLine(pen, x + w * 0.22f, y + h * 0.86f, x + w * 0.78f, y + h * 0.86f);
                }
                else if (k == "movie")
                {
                    g.DrawRectangle(pen, x + w * 0.14f, y + h * 0.16f, w * 0.72f, h * 0.68f);
                    g.DrawLine(pen, x + w * 0.30f, y + h * 0.16f, x + w * 0.30f, y + h * 0.84f);
                    g.DrawLine(pen, x + w * 0.70f, y + h * 0.16f, x + w * 0.70f, y + h * 0.84f);
                    g.DrawLine(pen, x + w * 0.14f, y + h * 0.50f, x + w * 0.86f, y + h * 0.50f);
                }
                else if (k == "tv" || k == "theater")
                {
                    g.DrawRectangle(pen, x + w * 0.12f, y + h * 0.22f, w * 0.76f, h * 0.54f);
                    g.DrawLine(pen, x + w * 0.34f, y + h * 0.86f, x + w * 0.66f, y + h * 0.86f);
                    g.DrawLine(pen, x + w * 0.50f, y + h * 0.76f, x + w * 0.50f, y + h * 0.86f);
                    if (k == "tv")
                    {
                        g.DrawLine(pen, x + w * 0.36f, y + h * 0.10f, x + w * 0.50f, y + h * 0.22f);
                        g.DrawLine(pen, x + w * 0.64f, y + h * 0.10f, x + w * 0.50f, y + h * 0.22f);
                    }
                }
                else if (k == "game")
                {
                    g.DrawEllipse(pen, x + w * 0.10f, y + h * 0.26f, w * 0.38f, h * 0.48f);
                    g.DrawEllipse(pen, x + w * 0.52f, y + h * 0.26f, w * 0.38f, h * 0.48f);
                    g.DrawLine(pen, x + w * 0.22f, y + h * 0.50f, x + w * 0.36f, y + h * 0.50f);
                    g.DrawLine(pen, x + w * 0.29f, y + h * 0.43f, x + w * 0.29f, y + h * 0.57f);
                    g.FillEllipse(brush, x + w * 0.68f, y + h * 0.44f, w * 0.12f, h * 0.12f);
                }
                else if (k == "music")
                {
                    g.DrawLine(pen, x + w * 0.36f, y + h * 0.74f, x + w * 0.36f, y + h * 0.22f);
                    g.DrawLine(pen, x + w * 0.76f, y + h * 0.66f, x + w * 0.76f, y + h * 0.16f);
                    g.DrawLine(pen, x + w * 0.36f, y + h * 0.22f, x + w * 0.76f, y + h * 0.16f);
                    g.FillEllipse(brush, x + w * 0.18f, y + h * 0.64f, w * 0.22f, h * 0.20f);
                    g.FillEllipse(brush, x + w * 0.58f, y + h * 0.56f, w * 0.22f, h * 0.20f);
                }
                else if (k == "folder")
                {
                    PointF[] fPts = new PointF[]
                    {
                        new PointF(x + w * 0.12f, y + h * 0.24f),
                        new PointF(x + w * 0.42f, y + h * 0.24f),
                        new PointF(x + w * 0.52f, y + h * 0.34f),
                        new PointF(x + w * 0.88f, y + h * 0.34f),
                        new PointF(x + w * 0.88f, y + h * 0.80f),
                        new PointF(x + w * 0.12f, y + h * 0.80f)
                    };
                    g.DrawPolygon(pen, fPts);
                }
                else if (k == "settings")
                {
                    g.DrawEllipse(pen, x + w * 0.30f, y + h * 0.30f, w * 0.40f, h * 0.40f);
                    g.DrawLine(pen, x + w * 0.50f, y + h * 0.10f, x + w * 0.50f, y + h * 0.24f);
                    g.DrawLine(pen, x + w * 0.50f, y + h * 0.76f, x + w * 0.50f, y + h * 0.90f);
                    g.DrawLine(pen, x + w * 0.10f, y + h * 0.50f, x + w * 0.24f, y + h * 0.50f);
                    g.DrawLine(pen, x + w * 0.76f, y + h * 0.50f, x + w * 0.90f, y + h * 0.50f);
                }
                else if (k == "search")
                {
                    g.DrawEllipse(pen, x + w * 0.14f, y + h * 0.14f, w * 0.54f, h * 0.54f);
                    g.DrawLine(pen, x + w * 0.60f, y + h * 0.60f, x + w * 0.86f, y + h * 0.86f);
                }
                else if (k == "qr")
                {
                    g.DrawRectangle(pen, x + w * 0.14f, y + h * 0.14f, w * 0.28f, h * 0.28f);
                    g.DrawRectangle(pen, x + w * 0.58f, y + h * 0.14f, w * 0.28f, h * 0.28f);
                    g.DrawRectangle(pen, x + w * 0.14f, y + h * 0.58f, w * 0.28f, h * 0.28f);
                    g.FillRectangle(brush, x + w * 0.60f, y + h * 0.60f, w * 0.24f, h * 0.24f);
                }
                else if (k == "star")
                {
                    PointF[] starPts = new PointF[10];
                    float cx = x + w * 0.5f;
                    float cy = y + h * 0.5f;
                    float rOut = Math.Min(w, h) * 0.46f;
                    float rIn = rOut * 0.42f;
                    for (int i = 0; i < 10; i++)
                    {
                        double ang = -Math.PI / 2.0 + i * (Math.PI / 5.0);
                        float r = (i % 2 == 0) ? rOut : rIn;
                        starPts[i] = new PointF(cx + (float)(Math.Cos(ang) * r), cy + (float)(Math.Sin(ang) * r));
                    }
                    g.FillPolygon(brush, starPts);
                }
                else if (k == "check")
                {
                    PointF[] chk = new PointF[]
                    {
                        new PointF(x + w * 0.18f, y + h * 0.52f),
                        new PointF(x + w * 0.42f, y + h * 0.76f),
                        new PointF(x + w * 0.84f, y + h * 0.26f)
                    };
                    g.DrawLines(pen, chk);
                }
                else if (k == "heart")
                {
                    PointF[] hPts = new PointF[]
                    {
                        new PointF(x + w * 0.50f, y + h * 0.84f),
                        new PointF(x + w * 0.14f, y + h * 0.44f),
                        new PointF(x + w * 0.30f, y + h * 0.20f),
                        new PointF(x + w * 0.50f, y + h * 0.34f),
                        new PointF(x + w * 0.70f, y + h * 0.20f),
                        new PointF(x + w * 0.86f, y + h * 0.44f)
                    };
                    g.FillPolygon(brush, hPts);
                }
            }
            g.SmoothingMode = prev;
        }

        public static void DrawLootStreamMark(Graphics g, RectangleF bounds)
        {
            if (g == null || bounds.Width < 8f || bounds.Height < 8f) return;
            g.SmoothingMode = SmoothingMode.AntiAlias;
            float sx = bounds.Width / 108f;
            float sy = bounds.Height / 108f;
            float ox = bounds.X;
            float oy = bounds.Y;

            RectangleF shieldRect = new RectangleF(ox + 6f * sx, oy + 6f * sy, 96f * sx, 96f * sy);
            using (GraphicsPath shieldPath = CreateScaledRoundedRect(shieldRect, 14f * sx))
            using (LinearGradientBrush shieldBr = new LinearGradientBrush(
                new PointF(ox + 6f * sx, oy + 6f * sy),
                new PointF(ox + 102f * sx, oy + 102f * sy),
                Color.FromArgb(11, 16, 28),
                Color.FromArgb(20, 34, 62)))
            {
                g.FillPath(shieldBr, shieldPath);
            }

            RectangleF ringRect = new RectangleF(ox + 9f * sx, oy + 9f * sy, 90f * sx, 90f * sy);
            using (GraphicsPath ringPath = CreateScaledRoundedRect(ringRect, 12f * sx))
            using (Pen ringPen = new Pen(Color.FromArgb(85, 0, 216, 255), Math.Max(1.0f, 2.5f * sx)))
            {
                g.DrawPath(ringPen, ringPath);
            }

            using (GraphicsPath arcPath = new GraphicsPath())
            {
                arcPath.AddBezier(
                    ox + 73f * sx, oy + 30f * sy,
                    ox + 83f * sx, oy + 42f * sy,
                    ox + 83f * sx, oy + 66f * sy,
                    ox + 73f * sx, oy + 78f * sy
                );
                using (Pen arcPen = new Pen(Color.FromArgb(16, 245, 158), Math.Max(1.6f, 5f * sx)))
                {
                    arcPen.StartCap = LineCap.Round;
                    arcPen.EndCap = LineCap.Round;
                    g.DrawPath(arcPen, arcPath);
                }
            }

            using (GraphicsPath prismPath = new GraphicsPath())
            {
                prismPath.AddBezier(
                    ox + 34f * sx, oy + 27f * sy,
                    ox + 34f * sx, oy + 23.8f * sy,
                    ox + 37.5f * sx, oy + 21.8f * sy,
                    ox + 40.2f * sx, oy + 23.5f * sy
                );
                prismPath.AddLine(ox + 40.2f * sx, oy + 23.5f * sy, ox + 73.5f * sx, oy + 48.5f * sy);
                prismPath.AddBezier(
                    ox + 73.5f * sx, oy + 48.5f * sy,
                    ox + 76.1f * sx, oy + 50.4f * sy,
                    ox + 76.1f * sx, oy + 57.6f * sy,
                    ox + 73.5f * sx, oy + 59.5f * sy
                );
                prismPath.AddLine(ox + 73.5f * sx, oy + 59.5f * sy, ox + 40.2f * sx, oy + 84.5f * sy);
                prismPath.AddBezier(
                    ox + 40.2f * sx, oy + 84.5f * sy,
                    ox + 37.5f * sx, oy + 86.2f * sy,
                    ox + 34f * sx, oy + 84.2f * sy,
                    ox + 34f * sx, oy + 81f * sy
                );
                prismPath.CloseFigure();

                using (LinearGradientBrush prismBr = new LinearGradientBrush(
                    new PointF(ox + 34f * sx, oy + 24f * sy),
                    new PointF(ox + 75f * sx, oy + 84f * sy),
                    Color.FromArgb(0, 216, 255),
                    Color.FromArgb(16, 245, 158)))
                {
                    g.FillPath(prismBr, prismPath);
                }
            }
        }

        private static GraphicsPath CreateScaledRoundedRect(RectangleF bounds, float radius)
        {
            GraphicsPath path = new GraphicsPath();
            float d = Math.Max(2f, Math.Min(radius * 2f, Math.Min(bounds.Width, bounds.Height)));
            path.AddArc(bounds.X, bounds.Y, d, d, 180, 90);
            path.AddArc(bounds.Right - d, bounds.Y, d, d, 270, 90);
            path.AddArc(bounds.Right - d, bounds.Bottom - d, d, d, 0, 90);
            path.AddArc(bounds.X, bounds.Bottom - d, d, d, 90, 90);
            path.CloseFigure();
            return path;
        }

        public static Icon CreateLootStreamIcon()
        {
            try
            {
                using (Bitmap bmp = new Bitmap(64, 64))
                using (Graphics g = Graphics.FromImage(bmp))
                {
                    g.Clear(Color.Transparent);
                    DrawLootStreamMark(g, new RectangleF(0f, 0f, 64f, 64f));
                    IntPtr hIcon = bmp.GetHicon();
                    return Icon.FromHandle(hIcon);
                }
            }
            catch
            {
                return null;
            }
        }

        public static Image LoadImageUnlocked(string path)
        {
            if (string.IsNullOrEmpty(path) || !File.Exists(path)) return null;
            try
            {
                byte[] bytes = File.ReadAllBytes(path);
                using (MemoryStream ms = new MemoryStream(bytes))
                using (Image raw = Image.FromStream(ms))
                {
                    return new Bitmap(raw);
                }
            }
            catch
            {
                return null;
            }
        }
    }

    internal sealed class WmpPlayerHost : AxHost
    {
        private object _ocx;
        private bool _initFailed;
        private double _pendingResumeSec;
        private string _lastError = "";

        public bool IsAvailable
        {
            get { return !_initFailed; }
        }

        public string LastError
        {
            get { return _lastError ?? ""; }
        }

        public WmpPlayerHost() : base("6bf52a52-394a-11d3-b153-00c04f79faa6")
        {
        }

        private void SafeConfigureOcx(object ocx)
        {
            if (ocx == null) return;
            try { SetProp(ocx, "uiMode", "none"); } catch { }
            try { SetProp(ocx, "stretchToFit", true); } catch { }
            try { SetProp(ocx, "enableContextMenu", false); } catch { }
            try
            {
                object settings = GetProp(ocx, "settings");
                if (settings != null)
                {
                    try { SetProp(settings, "autoStart", true); } catch { }
                    try { SetProp(settings, "volume", 85); } catch { }
                }
            }
            catch { }
        }

        protected override void AttachInterfaces()
        {
            try
            {
                _ocx = this.GetOcx();
                if (_ocx != null)
                {
                    _initFailed = false;
                    SafeConfigureOcx(_ocx);
                }
            }
            catch (Exception ex)
            {
                _lastError = ex.Message;
                _initFailed = true;
            }
        }

        private void EnsureOcx()
        {
            if (_ocx == null && !_initFailed)
            {
                try
                {
                    if (!this.IsHandleCreated)
                    {
                        this.CreateControl();
                    }
                    _ocx = this.GetOcx();
                    if (_ocx != null)
                    {
                        SafeConfigureOcx(_ocx);
                    }
                    else
                    {
                        _initFailed = true;
                        _lastError = "Windows Media Player ActiveX host returned null OCX.";
                    }
                }
                catch (Exception ex)
                {
                    _lastError = ex.Message;
                    _initFailed = true;
                }
            }
        }

        private DateTime _loadStartedUtc = DateTime.MinValue;

        public bool TryLoad(string filePath, double resumeSeconds)
        {
            try
            {
                _lastError = "";
                _loadStartedUtc = DateTime.UtcNow;
                _pendingResumeSec = (resumeSeconds > 2.0) ? resumeSeconds : 0.0;
                EnsureOcx();
                if (_ocx == null) return false;
                try
                {
                    object settings = GetProp(_ocx, "settings");
                    if (settings != null) SetProp(settings, "autoStart", true);
                }
                catch { }
                SetProp(_ocx, "URL", filePath);
                Play();
                return true;
            }
            catch (Exception ex)
            {
                _lastError = ex.Message;
                _pendingResumeSec = 0.0;
                return false;
            }
        }

        public void Play()
        {
            try
            {
                EnsureOcx();
                if (_ocx == null) return;
                object controls = GetProp(_ocx, "controls");
                if (controls != null) InvokeMethod(controls, "play");
            }
            catch { }
        }

        public void Pause()
        {
            try
            {
                EnsureOcx();
                if (_ocx == null) return;
                object controls = GetProp(_ocx, "controls");
                if (controls != null) InvokeMethod(controls, "pause");
            }
            catch { }
        }

        public void StopPlayback()
        {
            _pendingResumeSec = 0.0;
            try
            {
                if (_ocx == null) return;
                object controls = GetProp(_ocx, "controls");
                if (controls != null) InvokeMethod(controls, "stop");
                SetProp(_ocx, "URL", "");
            }
            catch { }
        }

        public void SeekToSeconds(double sec)
        {
            try
            {
                if (_ocx == null) return;
                object controls = GetProp(_ocx, "controls");
                if (controls != null) SetProp(controls, "currentPosition", Math.Max(0.0, sec));
            }
            catch { }
        }

        public void SetVolume(int volumePercent)
        {
            try
            {
                EnsureOcx();
                if (_ocx == null) return;
                object settings = GetProp(_ocx, "settings");
                if (settings != null) SetProp(settings, "volume", Math.Max(0, Math.Min(100, volumePercent)));
            }
            catch { }
        }

        public void SetMute(bool muted)
        {
            try
            {
                EnsureOcx();
                if (_ocx == null) return;
                object settings = GetProp(_ocx, "settings");
                if (settings != null) SetProp(settings, "mute", muted);
            }
            catch { }
        }

        public void GetStateSnapshot(out int playState, out double positionSec, out double durationSec)
        {
            playState = 0;
            positionSec = 0.0;
            durationSec = 0.0;
            try
            {
                if (_ocx == null) return;
                object ps = GetProp(_ocx, "playState");
                if (ps != null) playState = Convert.ToInt32(ps);
                object controls = GetProp(_ocx, "controls");
                if (controls != null)
                {
                    object pos = GetProp(controls, "currentPosition");
                    if (pos != null) positionSec = Convert.ToDouble(pos);
                }
                object media = GetProp(_ocx, "currentMedia");
                if (media != null)
                {
                    object dur = GetProp(media, "duration");
                    if (dur != null) durationSec = Convert.ToDouble(dur);
                }
                if (_pendingResumeSec > 2.0 && playState == 3 && durationSec > 0.0 && _pendingResumeSec < durationSec - 2.0)
                {
                    double jumpTo = _pendingResumeSec;
                    _pendingResumeSec = 0.0;
                    SeekToSeconds(jumpTo);
                    positionSec = jumpTo;
                }
            }
            catch { }
        }

        public void GetVideoHealth(out int playState, out int videoWidth, out int videoHeight, out double elapsedSec, out string errorMsg)
        {
            playState = 0;
            videoWidth = 0;
            videoHeight = 0;
            elapsedSec = (_loadStartedUtc == DateTime.MinValue) ? 0.0 : (DateTime.UtcNow - _loadStartedUtc).TotalSeconds;
            errorMsg = _lastError ?? "";
            try
            {
                if (_ocx == null) return;
                object ps = GetProp(_ocx, "playState");
                if (ps != null) playState = Convert.ToInt32(ps);
                object media = GetProp(_ocx, "currentMedia");
                if (media != null)
                {
                    try
                    {
                        object w = GetProp(media, "imageSourceWidth");
                        object h = GetProp(media, "imageSourceHeight");
                        if (w != null) videoWidth = Convert.ToInt32(w);
                        if (h != null) videoHeight = Convert.ToInt32(h);
                    }
                    catch { }
                }
                try
                {
                    object errObj = GetProp(_ocx, "Error");
                    if (errObj != null)
                    {
                        object cntObj = GetProp(errObj, "errorCount");
                        int cnt = cntObj != null ? Convert.ToInt32(cntObj) : 0;
                        if (cnt > 0)
                        {
                            object item0 = errObj.GetType().InvokeMember("Item", BindingFlags.GetProperty, null, errObj, new object[] { 0 });
                            if (item0 != null)
                            {
                                object desc = GetProp(item0, "errorDescription");
                                if (desc != null && !string.IsNullOrEmpty(desc.ToString()))
                                {
                                    errorMsg = desc.ToString();
                                }
                            }
                            if (string.IsNullOrEmpty(errorMsg)) errorMsg = "Windows Media Player error";
                        }
                    }
                }
                catch { }
            }
            catch { }
        }

        private static object GetProp(object target, string name)
        {
            return target.GetType().InvokeMember(name, BindingFlags.GetProperty, null, target, null);
        }

        private static void SetProp(object target, string name, object value)
        {
            target.GetType().InvokeMember(name, BindingFlags.SetProperty, null, target, new object[] { value });
        }

        private static void InvokeMethod(object target, string name)
        {
            target.GetType().InvokeMember(name, BindingFlags.InvokeMethod, null, target, null);
        }
    }

    internal sealed class WpfMediaPlayerHost : Control
    {
        private readonly ElementHost _host;
        private readonly System.Windows.Controls.MediaElement _media;
        private bool _initFailed;
        private bool _isOpened;
        private bool _isPlaying;
        private bool _isPaused;
        private bool _isEnded;
        private bool _hasFailed;
        private DateTime _loadStartedUtc = DateTime.MinValue;
        private double _pendingResumeSec;
        private string _lastError = "";

        public event Action<string> MediaFailedOccurred;

        public bool IsAvailable
        {
            get { return !_initFailed && _media != null; }
        }

        public string LastError
        {
            get { return _lastError ?? ""; }
        }

        public WpfMediaPlayerHost()
        {
            this.BackColor = Color.Black;
            try
            {
                _host = new ElementHost();
                _host.Dock = DockStyle.Fill;
                _host.BackColor = Color.Black;

                _media = new System.Windows.Controls.MediaElement();
                _media.LoadedBehavior = System.Windows.Controls.MediaState.Manual;
                _media.UnloadedBehavior = System.Windows.Controls.MediaState.Manual;
                _media.ScrubbingEnabled = true;
                _media.Stretch = System.Windows.Media.Stretch.Uniform;
                _media.Volume = 0.85;
                _media.IsMuted = false;

                _media.MediaOpened += delegate(object sender, System.Windows.RoutedEventArgs e)
                {
                    _isOpened = true;
                    _hasFailed = false;
                    _initFailed = false;
                    if (_pendingResumeSec > 2.0)
                    {
                        double jump = _pendingResumeSec;
                        _pendingResumeSec = 0.0;
                        try
                        {
                            if (_media.NaturalDuration.HasTimeSpan && jump < _media.NaturalDuration.TimeSpan.TotalSeconds - 2.0)
                            {
                                _media.Position = TimeSpan.FromSeconds(jump);
                            }
                        }
                        catch { }
                    }
                };

                _media.MediaEnded += delegate(object sender, System.Windows.RoutedEventArgs e)
                {
                    _isEnded = true;
                    _isPlaying = false;
                    _isPaused = false;
                };

                _media.MediaFailed += delegate(object sender, System.Windows.ExceptionRoutedEventArgs e)
                {
                    _lastError = (e != null && e.ErrorException != null) ? e.ErrorException.Message : "Unsupported codec or container";
                    _isPlaying = false;
                    _isOpened = false;
                    _hasFailed = true;
                    Action<string> handler = MediaFailedOccurred;
                    if (handler != null) handler(_lastError);
                };

                _host.Child = _media;
                this.Controls.Add(_host);
            }
            catch (Exception ex)
            {
                _initFailed = true;
                _hasFailed = true;
                _lastError = ex.Message;
            }
        }

        public bool TryLoad(string filePath, double resumeSeconds)
        {
            if (_initFailed || _media == null) return false;
            try
            {
                _lastError = "";
                _isOpened = false;
                _hasFailed = false;
                _isEnded = false;
                _isPaused = false;
                _isPlaying = false;
                _loadStartedUtc = DateTime.UtcNow;
                _pendingResumeSec = (resumeSeconds > 2.0) ? resumeSeconds : 0.0;

                _media.Stop();
                _media.Close();
                string fullPath = Path.GetFullPath(filePath);
                _media.Source = new Uri(fullPath);
                _media.Play();
                _isPlaying = true;
                return true;
            }
            catch (Exception ex)
            {
                _lastError = ex.Message;
                _isPlaying = false;
                _hasFailed = true;
                return false;
            }
        }

        public void Play()
        {
            if (_initFailed || _media == null) return;
            try
            {
                _media.Play();
                _isPlaying = true;
                _isPaused = false;
                _isEnded = false;
            }
            catch { }
        }

        public void Pause()
        {
            if (_initFailed || _media == null) return;
            try
            {
                _media.Pause();
                _isPlaying = false;
                _isPaused = true;
            }
            catch { }
        }

        public void StopPlayback()
        {
            _pendingResumeSec = 0.0;
            _isPlaying = false;
            _isPaused = false;
            _isEnded = false;
            _isOpened = false;
            _hasFailed = false;
            if (_initFailed || _media == null) return;
            try
            {
                _media.Stop();
                _media.Close();
                _media.Source = null;
            }
            catch { }
        }

        public void SeekToSeconds(double sec)
        {
            if (_initFailed || _media == null) return;
            try
            {
                _media.Position = TimeSpan.FromSeconds(Math.Max(0.0, sec));
            }
            catch { }
        }

        public void SetVolume(int volumePercent)
        {
            if (_initFailed || _media == null) return;
            try
            {
                double v = Math.Max(0, Math.Min(100, volumePercent)) / 100.0;
                _media.Volume = v;
            }
            catch { }
        }

        public void SetMute(bool muted)
        {
            if (_initFailed || _media == null) return;
            try
            {
                _media.IsMuted = muted;
            }
            catch { }
        }

        public void GetStateSnapshot(out int playState, out double positionSec, out double durationSec)
        {
            playState = 0;
            positionSec = 0.0;
            durationSec = 0.0;
            if (_initFailed || _media == null) return;
            try
            {
                if (_isEnded) playState = 8;
                else if (_isPlaying) playState = 3;
                else if (_isPaused || _isOpened) playState = 2;

                positionSec = Math.Max(0.0, _media.Position.TotalSeconds);
                if (_media.NaturalDuration.HasTimeSpan)
                {
                    durationSec = Math.Max(0.0, _media.NaturalDuration.TimeSpan.TotalSeconds);
                }
            }
            catch { }
        }

        public void GetVideoHealth(out bool isOpened, out bool hasFailed, out bool hasVideo, out int videoWidth, out int videoHeight, out double elapsedSec)
        {
            isOpened = _isOpened;
            hasFailed = _hasFailed || _initFailed;
            hasVideo = false;
            videoWidth = 0;
            videoHeight = 0;
            elapsedSec = (_loadStartedUtc == DateTime.MinValue) ? 0.0 : (DateTime.UtcNow - _loadStartedUtc).TotalSeconds;
            if (_initFailed || _media == null) return;
            try
            {
                hasVideo = _media.HasVideo;
                videoWidth = _media.NaturalVideoWidth;
                videoHeight = _media.NaturalVideoHeight;
            }
            catch { }
        }
    }

    public class MainForm : Form
    {
        private static readonly HashSet<string> VideoExtensions = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            ".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v", ".ts", ".ogv", ".wmv"
        };

        private static readonly HashSet<string> AudioExtensions = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            ".mp3", ".flac", ".wav", ".m4a", ".aac", ".ogg", ".opus"
        };

        private static readonly HashSet<string> RomExtensions = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            ".nes", ".sfc", ".smc", ".zip"
        };

        private enum AppTab
        {
            Home,
            Movies,
            TvShows,
            Games,
            Music,
            Theater,
            Folders,
            Settings
        }

        private readonly Color _bg = Color.FromArgb(8, 12, 21);
        private readonly Color _sidebarBg = Color.FromArgb(11, 16, 28);
        private readonly Color _surface = Color.FromArgb(17, 24, 41);
        private readonly Color _surfaceAlt = Color.FromArgb(24, 34, 56);
        private readonly Color _border = Color.FromArgb(34, 48, 77);
        private readonly Color _cyan = Color.FromArgb(0, 216, 255);
        private readonly Color _sky = Color.FromArgb(56, 189, 248);
        private readonly Color _green = Color.FromArgb(16, 245, 158);
        private readonly Color _purple = Color.FromArgb(167, 139, 250);
        private readonly Color _indigo = Color.FromArgb(129, 140, 248);
        private readonly Color _gold = Color.FromArgb(251, 191, 36);
        private readonly Color _coral = Color.FromArgb(251, 113, 133);
        private readonly Color _tintCyan = Color.FromArgb(14, 30, 48);
        private readonly Color _tintPurple = Color.FromArgb(24, 22, 46);
        private readonly Color _tintGold = Color.FromArgb(34, 29, 20);
        private readonly Color _tintGreen = Color.FromArgb(12, 34, 34);
        private readonly Color _tintCoral = Color.FromArgb(36, 20, 32);
        private readonly Color _textPrimary = Color.FromArgb(241, 245, 249);
        private readonly Color _textSecondary = Color.FromArgb(148, 163, 184);

        private readonly JavaScriptSerializer _json = new JavaScriptSerializer { MaxJsonLength = 32 * 1024 * 1024 };
        private readonly object _syncLock = new object();
        private readonly string _stateFilePath;
        private readonly List<string> _activityLog = new List<string>();
        private readonly List<Image> _cardBitmaps = new List<Image>();

        private HostState _state;
        private List<MediaEntry> _catalog = new List<MediaEntry>();
        private Dictionary<string, MediaEntry> _catalogById = new Dictionary<string, MediaEntry>();
        private HttpListener _listener;
        private Thread _listenerThread;
        private UdpClient _udpDiscovery;
        private Thread _udpThread;
        private volatile bool _isRunning;
        private volatile bool _isEnrichingAll;
        private string _quickCode;

        // Navigation & Filter State
        private AppTab _activeTab = AppTab.Home;
        private string _libraryFilter = "ALL"; // ALL, FAV, UNWATCHED, NEEDSMETA
        private string _searchQuery = "";
        private string _selectedSeriesKey = null;
        private int? _selectedSeasonNumber = null;
        private int _homeSpotlightIndex = 0;
        private bool _isFullscreen = false;
        private FormBorderStyle _savedBorderStyle;
        private FormWindowState _savedWindowState;

        // Top Bar & Sidebar Controls
        private Panel _topBar;
        private Panel _sidebar;
        private Panel _mainContentHost;
        private TextBox _txtSearch;
        private Button _btnLanStatus;
        private Label _lblSidebarQuickCode;
        private Button _navHome;
        private Button _navMovies;
        private Button _navTv;
        private Button _navGames;
        private Button _navMusic;
        private Button _navTheater;
        private Button _navFolders;
        private Button _navSettings;

        // Server, Settings & Folder Controls
        private Panel _foldersPage;
        private Panel _settingsPage;
        private TextBox _txtServerName;
        private TextBox _txtPort;
        private TextBox _txtPin;
        private TextBox _txtTmdbKey;
        private TextBox _txtOmdbKey;
        private Label _lblMetaKeyStatus;
        private Label _lblServerStatusPill;
        private Label _lblLanUrl;
        private Label _lblQuickCode;
        private Label _lblMediaCount;
        private Button _btnToggleServer;
        private CheckBox _chkUseHttps;
        private Label _lblHttpsStatus;
        private CheckBox _chkUdpDiscovery;
        private CheckBox _chkAutoWebFallback;
        private CheckBox _chkPreferWebPlayer;
        private CheckBox _chkLaunchOnStartup;
        private TextBox _txtRetroArchPath;
        private TextBox _txtRetroArchCoresDir;
        private CheckBox _chkPreferNativeRetroArch;
        private Label _lblRetroArchStatus;
        private CheckBox _chkRemoteAccessTailscale;
        private Label _lblTailscaleStatus;
        private Label _lblFoldersTailscaleUrl;
        private LinkLabel _lnkTailscaleDownload;
        private volatile bool _tailscaleChecking;
        private bool _tailscaleInstalled = true;
        private bool _tailscaleLoggedIn = false;
        private string _tailscaleIpv4 = "";
        private string _tailscaleStatusMessage = "Remote access off";
        private volatile bool _httpsActive;
        private bool _autoWebFallbackTriggeredForCurrent;
        private ListBox _lstFolders;
        private ListBox _lstPairedDevices;
        private TextBox _txtLog;

        // Home QR Controls
        private PictureBox _picHomeQr;
        private Label _lblHomeQuickCode;
        private Label _lblHomeLanUrl;
        private Label _lblHomeTailscaleUrl;

        // Library Grid Container
        private Panel _libraryPage;
        private FlowLayoutPanel _mediaGrid;
        private Label _lblPageHeading;
        private Label _lblPageSubheading;
        private Panel _filterBar;
        private Button _btnFilterAll;
        private Button _btnFilterFav;
        private Button _btnFilterUnwatched;
        private Button _btnFilterNeedsMeta;

        // Theater Player & Now Playing Mini-Bar
        private Panel _theaterPage;
        private Panel _theaterVideoFrame;
        private WpfMediaPlayerHost _wpfHost;
        private WmpPlayerHost _wmpHost;
        private bool _useWpfEngine = true;
        private double _lastLoadResumeSec = 0.0;
        private bool _triedWmpFallbackForCurrent = false;
        private Panel _audioStagePanel;
        private PictureBox _picAudioArt;
        private Label _lblAudioStageTitle;
        private Label _lblAudioStageSub;
        private Panel _wmpFallbackPanel;
        private Label _lblFallbackReason;
        private Label _lblTheaterTitle;
        private Label _lblTheaterSub;
        private Label _lblTheaterTime;
        private Button _btnTheaterPlayPause;
        private Button _btnTheaterFav;
        private Button _btnTheaterWatched;
        private Button _btnTheaterMute;
        private CyberPillButton _btnTheaterFullscreen;
        private CinemaSlider _seekBar;
        private CinemaSlider _volumeBar;
        private bool _isSeekingDrag;
        private bool _isMuted;

        private Panel _miniPlayerBar;
        private Label _lblMiniNowPlaying;
        private Button _btnMiniPlayPause;

        private System.Windows.Forms.Timer _playbackTimer;
        private List<MediaEntry> _activePlaylist = new List<MediaEntry>();
        private MediaEntry _currentItem;
        private long _lastProgressPersistMs;
        private long _lastDesktopWatchSampleUtcMs;
        private string _activeDesktopWatchSessionId = "";
        private Icon _appIcon;
        private readonly Dictionary<string, Dictionary<string, object>> _metadataCache = new Dictionary<string, Dictionary<string, object>>();
        private readonly Dictionary<string, Dictionary<int, Dictionary<string, object>>> _seasonEpisodesCache = new Dictionary<string, Dictionary<int, Dictionary<string, object>>>();
        private readonly Dictionary<string, Image> _remotePosterCache = new Dictionary<string, Image>();
        private readonly List<string> _remotePosterOrder = new List<string>();
        private readonly HashSet<string> _remotePosterInFlight = new HashSet<string>();

        // GitHub Auto-Updater State & Controls
        private const string DefaultGitHubRepo = "BIGBKOG/LootStream";
        private const long UpdateCheckIntervalSeconds = 60L;
        private readonly object _updateCheckLock = new object();
        private volatile bool _isCheckingUpdates;
        private volatile bool _isInstallingUpdate;
        private string _updateStatusCode = "idle";
        private bool _updateAvailable = false;
        private string _updateLatestTag = "";
        private string _updateReleaseName = "";
        private string _updateReleaseNotes = "";
        private string _updateReleaseUrl = "https://github.com/BIGBKOG/LootStream/releases";
        private string _updateAssetName = "";
        private string _updateAssetUrl = "";
        private long _updateAssetSize = 0;
        private string _updatePublishedAt = "";
        private string _updateReleaseStamp = "";
        private string _updateMessage = "Checks BIGBKOG/LootStream GitHub Releases automatically.";
        private string _updateError = "";

        private CyberPillButton _btnProfileTop;
        private CyberPillButton _btnUpdatesTop;
        private Panel _updateBannerHost;
        private Label _lblUpdateBannerTitle;
        private Label _lblUpdateBannerSub;
        private Label _lblUpdateCardStatus;
        private CheckBox _chkAutoCheckUpdates;
        private Button _btnInstallUpdateCard;
        private Label _lblSettingsActiveProfile;
        private List<CyberPillButton> _settingsRatingBtns = new List<CyberPillButton>();
        private volatile bool _listenerBoundWildcard = false;
        private string _lastBoundLocalIpsCsv = "";
        private NetworkAddressChangedEventHandler _networkChangedHandler;
        private static readonly string[] ContentRatingLimits = new string[] { "G", "PG", "PG-13", "R", "NC-17" };
        private static readonly string[] ProfileAvatarPalette = new string[] { "#00E5FF", "#A855F7", "#FF6B6B", "#34D399", "#FBBF24", "#38BDF8", "#F472B6" };

        public MainForm()
        {
            _json.MaxJsonLength = 32 * 1024 * 1024;
            string appData = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
                "LootStreamHost"
            );
            Directory.CreateDirectory(appData);
            RestrictPathToCurrentUser(appData, true);
            _stateFilePath = Path.Combine(appData, "state.json");
            RestrictPathToCurrentUser(_stateFilePath, false);
            _state = LoadState();
            if (_state.PairedDevices == null) _state.PairedDevices = new List<PairedDeviceInfo>();
            if (_state.Folders == null) _state.Folders = new List<string>();
            if (_state.ValidTokens == null) _state.ValidTokens = new List<string>();
            if (_state.Progress == null) _state.Progress = new Dictionary<string, ItemProgress>();
            if (_state.MetadataById == null) _state.MetadataById = new Dictionary<string, MediaMetadataInfo>();
            if (_state.Profiles == null) _state.Profiles = new List<HostProfileInfo>();
            if (_state.WatchEvents == null) _state.WatchEvents = new List<WatchEventInfo>();
            EnsureProfilesInitialized();

            if (_state.Folders.Count == 0)
            {
                string videos = Environment.GetFolderPath(Environment.SpecialFolder.MyVideos);
                string music = Environment.GetFolderPath(Environment.SpecialFolder.MyMusic);
                if (!string.IsNullOrEmpty(videos) && Directory.Exists(videos)) _state.Folders.Add(videos);
                if (!string.IsNullOrEmpty(music) && Directory.Exists(music)) _state.Folders.Add(music);
            }

            _quickCode = GenerateSixDigitCode();
            InitializeDesktopAppUi();
            RescanLibrary();
            StartServer();
            SwitchTab(AppTab.Home);
            RefreshProfileUi();
            if (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value)
            {
                RefreshTailscaleStatusAsync(false, false);
            }
            _networkChangedHandler = delegate
            {
                OnHostNetworkAddressChanged();
            };
            try { NetworkChange.NetworkAddressChanged += _networkChangedHandler; } catch { }
            TriggerBackgroundUpdateCheck(false, 2000);
            if (!_state.ProfileSetupCompleted)
            {
                this.Shown += delegate
                {
                    if (!_state.ProfileSetupCompleted)
                    {
                        this.BeginInvoke((System.Action)delegate
                        {
                            ShowProfilesDialog(true);
                        });
                    }
                };
            }
        }

        private void OnHostNetworkAddressChanged()
        {
            try
            {
                Thread debounce = new Thread((ThreadStart)delegate
                {
                    try
                    {
                        Thread.Sleep(900);
                        if (this.IsDisposed) return;
                        List<string> currentIps = GetAllLocalIpv4Addresses();
                        string currentCsv = string.Join(",", currentIps.ToArray());
                        bool ipsChanged = !string.Equals(currentCsv, _lastBoundLocalIpsCsv, StringComparison.Ordinal);

                        if (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value)
                        {
                            RefreshTailscaleStatusAsync(false, false);
                        }

                        if (_isRunning && ipsChanged)
                        {
                            if (!_listenerBoundWildcard)
                            {
                                AppendLog("Network interface change detected - rebinding server prefixes (" + currentCsv + ")");
                                RunOnUi(delegate { RestartServerCleanly(); });
                            }
                            else
                            {
                                _lastBoundLocalIpsCsv = currentCsv;
                                RunOnUi(delegate
                                {
                                    string lanUrl = GetLanUrl();
                                    if (_lblLanUrl != null) _lblLanUrl.Text = "LAN: " + lanUrl;
                                    if (_btnLanStatus != null && _isRunning) _btnLanStatus.Text = "ONLINE  " + lanUrl;
                                    if (_lblHomeLanUrl != null) _lblHomeLanUrl.Text = lanUrl;
                                    UpdateQrAndAddressLabels();
                                    RefreshSettingsUi();
                                });
                            }
                        }
                    }
                    catch { }
                });
                debounce.IsBackground = true;
                debounce.Start();
            }
            catch { }
        }

        private static string NormalizeContentRating(string raw)
        {
            string s = (raw ?? "").Trim().ToUpperInvariant();
            if (string.IsNullOrEmpty(s) || s == "N/A" || s == "NA" || s == "NONE" || s == "UNRATED" || s == "NOT RATED" || s == "NR" || s == "UNKNOWN")
            {
                return "";
            }
            string compact = s.Replace(" ", "").Replace("_", "-");
            if (compact == "G" || compact == "TV-Y" || compact == "TV-Y7" || compact == "TV-Y7-FV" || compact == "TV-G" || compact == "APPROVED" || compact == "PASSED") return "G";
            if (compact == "PG" || compact == "TV-PG" || compact == "GP" || compact == "M/PG") return "PG";
            if (compact == "PG-13" || compact == "PG13" || compact == "TV-14" || compact == "TV14") return "PG-13";
            if (compact == "R" || compact == "TV-MA" || compact == "TVMA" || compact == "M") return "R";
            if (compact == "NC-17" || compact == "NC17" || compact == "X" || compact == "AO") return "NC-17";
            return "";
        }

        private static string NormalizeProfileMaxRating(string raw, string fallback)
        {
            string norm = NormalizeContentRating(raw);
            if (!string.IsNullOrEmpty(norm)) return norm;
            return !string.IsNullOrEmpty(fallback) ? fallback : "NC-17";
        }

        private static int GetContentRatingRank(string norm)
        {
            if (norm == "G") return 1;
            if (norm == "PG") return 2;
            if (norm == "PG-13") return 3;
            if (norm == "R") return 4;
            if (norm == "NC-17") return 5;
            return 0;
        }

        private static bool IsRatingAllowedForProfile(string itemRating, string maxRating)
        {
            string limitNorm = NormalizeProfileMaxRating(maxRating, "NC-17");
            string itemNorm = NormalizeContentRating(itemRating);
            if (string.IsNullOrEmpty(itemNorm)) return true;
            return GetContentRatingRank(itemNorm) <= GetContentRatingRank(limitNorm);
        }

        private void EnsureProfilesInitialized()
        {
            lock (_syncLock)
            {
                if (_state.Profiles == null) _state.Profiles = new List<HostProfileInfo>();
                long nowMs = ToUnixMs(DateTime.UtcNow);
                if (_state.Profiles.Count == 0)
                {
                    HostProfileInfo def = new HostProfileInfo();
                    def.id = "main";
                    def.name = "Main";
                    def.maxRating = "NC-17";
                    def.avatarColorHex = ProfileAvatarPalette[0];
                    def.isDefault = true;
                    def.createdAt = nowMs;
                    def.updatedAt = nowMs;
                    _state.Profiles.Add(def);
                    _state.ActiveProfileId = "main";
                }
                else
                {
                    bool hasDefault = false;
                    bool hasActive = false;
                    foreach (HostProfileInfo p in _state.Profiles)
                    {
                        if (string.IsNullOrEmpty(p.id)) p.id = Guid.NewGuid().ToString("N").Substring(0, 8);
                        if (string.IsNullOrEmpty(p.name)) p.name = "Profile";
                        p.maxRating = NormalizeProfileMaxRating(p.maxRating, "NC-17");
                        if (string.IsNullOrEmpty(p.avatarColorHex)) p.avatarColorHex = ProfileAvatarPalette[0];
                        if (p.isDefault) hasDefault = true;
                        if (p.id == _state.ActiveProfileId) hasActive = true;
                    }
                    if (!hasDefault) _state.Profiles[0].isDefault = true;
                    if (!hasActive) _state.ActiveProfileId = _state.Profiles[0].id;
                }
            }
        }

        private HostProfileInfo GetActiveProfile()
        {
            lock (_syncLock)
            {
                EnsureProfilesInitialized();
                foreach (HostProfileInfo p in _state.Profiles)
                {
                    if (p.id == _state.ActiveProfileId) return p;
                }
                return _state.Profiles[0];
            }
        }

        private void RecordWatchEvent(
            string itemId,
            long watchedDeltaMs,
            string profileId,
            string profileName,
            int hourOfDay,
            int dayOfWeek,
            string clientEventId,
            List<string> explicitGenres,
            string explicitTitle,
            string explicitMediaType)
        {
            if (watchedDeltaMs <= 0) return;
            lock (_syncLock)
            {
                EnsureProfilesInitialized();
                if (_state.WatchEvents == null) _state.WatchEvents = new List<WatchEventInfo>();

                DateTime nowLocal = DateTime.Now;
                long nowMs = ToUnixMs(DateTime.UtcNow);
                int effHour = (hourOfDay >= 0 && hourOfDay <= 23) ? hourOfDay : nowLocal.Hour;
                int effDow = (dayOfWeek >= 0 && dayOfWeek <= 6) ? dayOfWeek : ((int)nowLocal.DayOfWeek);

                string pid = !string.IsNullOrEmpty(profileId) ? profileId.Trim() : "";
                string pname = !string.IsNullOrEmpty(profileName) ? profileName.Trim() : "";
                HostProfileInfo matchedProf = null;
                if (!string.IsNullOrEmpty(pid))
                {
                    foreach (HostProfileInfo p in _state.Profiles)
                    {
                        if (p.id == pid) { matchedProf = p; break; }
                    }
                }
                if (matchedProf == null)
                {
                    foreach (HostProfileInfo p in _state.Profiles)
                    {
                        if (p.id == _state.ActiveProfileId) { matchedProf = p; break; }
                    }
                    if (matchedProf == null && _state.Profiles.Count > 0) matchedProf = _state.Profiles[0];
                }
                if (string.IsNullOrEmpty(pid) && matchedProf != null) pid = matchedProf.id ?? "main";
                if (string.IsNullOrEmpty(pname) && matchedProf != null) pname = matchedProf.name ?? "Main";

                MediaEntry entry = null;
                if (!string.IsNullOrEmpty(itemId) && _catalogById.ContainsKey(itemId)) entry = _catalogById[itemId];
                MediaMetadataInfo meta = null;
                if (!string.IsNullOrEmpty(itemId) && _state.MetadataById != null && _state.MetadataById.ContainsKey(itemId)) meta = _state.MetadataById[itemId];

                string effTitle = !string.IsNullOrEmpty(explicitTitle)
                    ? explicitTitle.Trim()
                    : ((meta != null && !string.IsNullOrEmpty(meta.Title)) ? meta.Title : (entry != null ? (entry.Title ?? "Untitled") : "Untitled"));
                string effType = !string.IsNullOrEmpty(explicitMediaType)
                    ? explicitMediaType.Trim()
                    : ((meta != null && !string.IsNullOrEmpty(meta.MediaType)) ? meta.MediaType : (entry != null ? (entry.MediaType ?? "VIDEO") : "VIDEO"));

                List<string> genresList = new List<string>();
                if (explicitGenres != null)
                {
                    foreach (string g in explicitGenres)
                    {
                        if (!string.IsNullOrEmpty(g) && g.Trim().Length > 0) genresList.Add(g.Trim());
                    }
                }
                if (genresList.Count == 0 && meta != null && meta.Genres != null)
                {
                    foreach (string g in meta.Genres)
                    {
                        if (!string.IsNullOrEmpty(g) && g.Trim().Length > 0) genresList.Add(g.Trim());
                    }
                }

                string cleanClientId = !string.IsNullOrEmpty(clientEventId) ? clientEventId.Trim() : "";
                string dateBucket = nowLocal.ToString("yyyy-MM-dd");
                string bucketId = !string.IsNullOrEmpty(cleanClientId)
                    ? cleanClientId
                    : string.Format("evt_{0}_{1}_{2}_{3}_{4}", pid, itemId, dateBucket, effDow, effHour);

                WatchEventInfo existing = null;
                for (int i = _state.WatchEvents.Count - 1; i >= 0; i--)
                {
                    WatchEventInfo ev = _state.WatchEvents[i];
                    if (ev == null) continue;
                    if (!string.IsNullOrEmpty(cleanClientId) && ev.clientEventId == cleanClientId)
                    {
                        existing = ev;
                        break;
                    }
                    if (ev.id == bucketId)
                    {
                        existing = ev;
                        break;
                    }
                }

                if (existing != null)
                {
                    existing.watchedMs += watchedDeltaMs;
                    existing.timestampMs = nowMs;
                    existing.hourOfDay = effHour;
                    existing.dayOfWeek = effDow;
                    if ((existing.genres == null || existing.genres.Count == 0) && genresList.Count > 0)
                    {
                        existing.genres = genresList;
                    }
                }
                else
                {
                    WatchEventInfo created = new WatchEventInfo();
                    created.id = bucketId;
                    created.clientEventId = cleanClientId;
                    created.profileId = pid;
                    created.profileName = pname;
                    created.itemId = itemId;
                    created.title = effTitle;
                    created.mediaType = effType;
                    created.genres = genresList;
                    created.watchedMs = watchedDeltaMs;
                    created.startedAtMs = Math.Max(0L, nowMs - watchedDeltaMs);
                    created.timestampMs = nowMs;
                    created.hourOfDay = effHour;
                    created.dayOfWeek = effDow;
                    _state.WatchEvents.Add(created);
                    if (_state.WatchEvents.Count > 4000)
                    {
                        _state.WatchEvents.RemoveRange(0, _state.WatchEvents.Count - 4000);
                    }
                }
            }
        }

        private List<WatchEventInfo> SnapshotWatchEvents()
        {
            lock (_syncLock)
            {
                if (_state.WatchEvents == null) return new List<WatchEventInfo>();
                return new List<WatchEventInfo>(_state.WatchEvents);
            }
        }

        private static Dictionary<string, object> ProfileToDict(HostProfileInfo p)
        {
            Dictionary<string, object> d = new Dictionary<string, object>();
            d["id"] = p.id ?? "";
            d["name"] = p.name ?? "Profile";
            d["maxRating"] = NormalizeProfileMaxRating(p.maxRating, "NC-17");
            d["avatarColorHex"] = !string.IsNullOrEmpty(p.avatarColorHex) ? p.avatarColorHex : ProfileAvatarPalette[0];
            d["isDefault"] = p.isDefault;
            d["createdAt"] = p.createdAt;
            d["updatedAt"] = p.updatedAt;
            return d;
        }

        private List<Dictionary<string, object>> GetProfilesDictListLocked()
        {
            EnsureProfilesInitialized();
            List<Dictionary<string, object>> list = new List<Dictionary<string, object>>();
            foreach (HostProfileInfo p in _state.Profiles)
            {
                list.Add(ProfileToDict(p));
            }
            return list;
        }

        private Dictionary<string, object> BuildProfilesPayload()
        {
            lock (_syncLock)
            {
                EnsureProfilesInitialized();
                Dictionary<string, object> d = new Dictionary<string, object>();
                d["profiles"] = GetProfilesDictListLocked();
                d["activeProfileId"] = _state.ActiveProfileId;
                d["profileSetupCompleted"] = _state.ProfileSetupCompleted;
                return d;
            }
        }

        private void CreateProfile(string name, string maxRating, string avatarColorHex, bool select, out bool ok, out Dictionary<string, object> resp)
        {
            string cleanName = (name ?? "").Trim();
            if (cleanName.Length > 32) cleanName = cleanName.Substring(0, 32);
            if (string.IsNullOrEmpty(cleanName))
            {
                ok = false;
                resp = new Dictionary<string, object> { { "ok", false }, { "error", "Profile name is required" } };
                return;
            }
            string normRating = NormalizeProfileMaxRating(maxRating, "NC-17");
            lock (_syncLock)
            {
                EnsureProfilesInitialized();
                long nowMs = ToUnixMs(DateTime.UtcNow);
                string slug = Regex.Replace(cleanName.ToLowerInvariant(), @"[^a-z0-9]+", "-").Trim('-');
                if (string.IsNullOrEmpty(slug)) slug = "profile";
                if (slug.Length > 16) slug = slug.Substring(0, 16);
                string pid = slug + "-" + Guid.NewGuid().ToString("N").Substring(0, 6);
                string color = !string.IsNullOrEmpty(avatarColorHex) ? avatarColorHex.Trim() : ProfileAvatarPalette[_state.Profiles.Count % ProfileAvatarPalette.Length];

                HostProfileInfo prof = new HostProfileInfo();
                prof.id = pid;
                prof.name = cleanName;
                prof.maxRating = normRating;
                prof.avatarColorHex = color;
                prof.isDefault = false;
                prof.createdAt = nowMs;
                prof.updatedAt = nowMs;
                _state.Profiles.Add(prof);
                if (select) _state.ActiveProfileId = pid;
                _state.ProfileSetupCompleted = true;
                SaveState();

                ok = true;
                resp = new Dictionary<string, object>();
                resp["ok"] = true;
                resp["profile"] = ProfileToDict(prof);
                resp["profiles"] = GetProfilesDictListLocked();
                resp["activeProfileId"] = _state.ActiveProfileId;
                resp["profileSetupCompleted"] = _state.ProfileSetupCompleted;
            }
            AppendLog("Created profile '" + cleanName + "' (max " + normRating + ")");
            RunOnUi(delegate { RefreshProfileUi(); RenderActiveTab(); });
        }

        private void SelectProfile(string profileId, out bool ok, out Dictionary<string, object> resp)
        {
            string pid = (profileId ?? "").Trim();
            string switchedName = "";
            string switchedRating = "";
            lock (_syncLock)
            {
                EnsureProfilesInitialized();
                HostProfileInfo match = null;
                foreach (HostProfileInfo p in _state.Profiles)
                {
                    if (p.id == pid) { match = p; break; }
                }
                if (match == null)
                {
                    ok = false;
                    resp = new Dictionary<string, object> { { "ok", false }, { "error", "Profile not found" } };
                    return;
                }
                _state.ActiveProfileId = pid;
                _state.ProfileSetupCompleted = true;
                SaveState();
                switchedName = match.name;
                switchedRating = match.maxRating;
                ok = true;
                resp = new Dictionary<string, object>();
                resp["ok"] = true;
                resp["profile"] = ProfileToDict(match);
                resp["profiles"] = GetProfilesDictListLocked();
                resp["activeProfileId"] = _state.ActiveProfileId;
                resp["profileSetupCompleted"] = _state.ProfileSetupCompleted;
            }
            AppendLog("Switched active profile to '" + switchedName + "' (max " + switchedRating + ")");
            RunOnUi(delegate { RefreshProfileUi(); RenderActiveTab(); });
        }

        private void UpdateProfile(string profileId, string name, string maxRating, string avatarColorHex, bool markComplete, out bool ok, out Dictionary<string, object> resp)
        {
            string pid = (profileId ?? "").Trim();
            string updatedName = "";
            string updatedRating = "";
            lock (_syncLock)
            {
                EnsureProfilesInitialized();
                HostProfileInfo match = null;
                foreach (HostProfileInfo p in _state.Profiles)
                {
                    if (p.id == pid) { match = p; break; }
                }
                if (match == null)
                {
                    ok = false;
                    resp = new Dictionary<string, object> { { "ok", false }, { "error", "Profile not found" } };
                    return;
                }
                if (name != null)
                {
                    string cleanName = name.Trim();
                    if (cleanName.Length > 32) cleanName = cleanName.Substring(0, 32);
                    if (string.IsNullOrEmpty(cleanName))
                    {
                        ok = false;
                        resp = new Dictionary<string, object> { { "ok", false }, { "error", "Profile name cannot be empty" } };
                        return;
                    }
                    match.name = cleanName;
                }
                if (maxRating != null)
                {
                    match.maxRating = NormalizeProfileMaxRating(maxRating, match.maxRating);
                }
                if (!string.IsNullOrEmpty(avatarColorHex))
                {
                    match.avatarColorHex = avatarColorHex.Trim();
                }
                match.updatedAt = ToUnixMs(DateTime.UtcNow);
                if (markComplete) _state.ProfileSetupCompleted = true;
                SaveState();
                updatedName = match.name;
                updatedRating = match.maxRating;
                ok = true;
                resp = new Dictionary<string, object>();
                resp["ok"] = true;
                resp["profile"] = ProfileToDict(match);
                resp["profiles"] = GetProfilesDictListLocked();
                resp["activeProfileId"] = _state.ActiveProfileId;
                resp["profileSetupCompleted"] = _state.ProfileSetupCompleted;
            }
            AppendLog("Updated profile '" + updatedName + "' (max " + updatedRating + ")");
            RunOnUi(delegate { RefreshProfileUi(); RenderActiveTab(); });
        }

        private void DeleteProfile(string profileId, out bool ok, out Dictionary<string, object> resp)
        {
            string pid = (profileId ?? "").Trim();
            lock (_syncLock)
            {
                EnsureProfilesInitialized();
                if (_state.Profiles.Count <= 1)
                {
                    ok = false;
                    resp = new Dictionary<string, object> { { "ok", false }, { "error", "At least one profile must remain on the host" } };
                    return;
                }
                int idx = -1;
                for (int i = 0; i < _state.Profiles.Count; i++)
                {
                    if (_state.Profiles[i].id == pid) { idx = i; break; }
                }
                if (idx < 0)
                {
                    ok = false;
                    resp = new Dictionary<string, object> { { "ok", false }, { "error", "Profile not found" } };
                    return;
                }
                _state.Profiles.RemoveAt(idx);
                bool hasDef = false;
                foreach (HostProfileInfo p in _state.Profiles)
                {
                    if (p.isDefault) { hasDef = true; break; }
                }
                if (!hasDef) _state.Profiles[0].isDefault = true;
                if (_state.ActiveProfileId == pid) _state.ActiveProfileId = _state.Profiles[0].id;
                SaveState();
                ok = true;
                resp = new Dictionary<string, object>();
                resp["ok"] = true;
                resp["profiles"] = GetProfilesDictListLocked();
                resp["activeProfileId"] = _state.ActiveProfileId;
                resp["profileSetupCompleted"] = _state.ProfileSetupCompleted;
            }
            RunOnUi(delegate { RefreshProfileUi(); RenderActiveTab(); });
        }

        private static Dictionary<string, string> BuildSeriesRatingMap(List<MediaEntry> catalog, Dictionary<string, MediaMetadataInfo> metaMap)
        {
            Dictionary<string, string> map = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            if (catalog == null || metaMap == null) return map;
            foreach (MediaEntry e in catalog)
            {
                string sKey = !string.IsNullOrEmpty(e.SeriesName)
                    ? e.SeriesName.Trim()
                    : ((e.MediaType == "SERIES") ? (e.Title ?? "").Trim() : "");
                if (string.IsNullOrEmpty(sKey) || map.ContainsKey(sKey)) continue;
                MediaMetadataInfo m = metaMap.ContainsKey(e.Id) ? metaMap[e.Id] : null;
                if (m != null && !string.IsNullOrEmpty(m.ContentRating))
                {
                    string nr = NormalizeContentRating(m.ContentRating);
                    if (!string.IsNullOrEmpty(nr)) map[sKey] = nr;
                }
            }
            return map;
        }

        private static string ResolveEffectiveContentRating(MediaEntry e, MediaMetadataInfo meta, Dictionary<string, string> seriesRatingMap)
        {
            if (meta != null && !string.IsNullOrEmpty(meta.ContentRating))
            {
                string direct = NormalizeContentRating(meta.ContentRating);
                if (!string.IsNullOrEmpty(direct)) return direct;
            }
            if (e != null && seriesRatingMap != null)
            {
                string sKey = !string.IsNullOrEmpty(e.SeriesName)
                    ? e.SeriesName.Trim()
                    : ((e.MediaType == "SERIES") ? (e.Title ?? "").Trim() : "");
                if (!string.IsNullOrEmpty(sKey) && seriesRatingMap.ContainsKey(sKey))
                {
                    return seriesRatingMap[sKey];
                }
            }
            return "";
        }

        private void RefreshProfileUi()
        {
            RunOnUi(delegate
            {
                HostProfileInfo active = GetActiveProfile();
                string maxR = NormalizeProfileMaxRating(active.maxRating, "NC-17");
                if (_btnProfileTop != null)
                {
                    _btnProfileTop.Text = active.name + " · " + maxR;
                    _btnProfileTop.ForeColor = maxR == "PG-13" || maxR == "PG" || maxR == "G" ? _green : _cyan;
                    _btnProfileTop.Invalidate();
                }
                if (_lblSettingsActiveProfile != null)
                {
                    _lblSettingsActiveProfile.Text = "Active Host Profile: " + active.name + "  |  Current Rating Limit: " + maxR + " (syncs to Android)";
                }
                for (int i = 0; i < _settingsRatingBtns.Count; i++)
                {
                    CyberPillButton b = _settingsRatingBtns[i];
                    if (b == null) continue;
                    string rCode = b.Tag != null ? b.Tag.ToString() : "";
                    bool sel = (rCode == maxR);
                    b.BackColor = sel ? _cyan : _surfaceAlt;
                    b.ForeColor = sel ? _bg : _textPrimary;
                    b.PillBorderColor = sel ? _cyan : _border;
                    b.Invalidate();
                }
                UpdateSidebarCounts();
            });
        }

        private void ShowProfilesDialog(bool isFirstRun)
        {
            Form dlg = new Form();
            dlg.Text = isFirstRun ? "Welcome — Create Your Host Profile" : "Host Profiles & Content Ratings";
            dlg.Size = new Size(560, 560);
            dlg.FormBorderStyle = FormBorderStyle.FixedDialog;
            dlg.MaximizeBox = false;
            dlg.MinimizeBox = false;
            dlg.StartPosition = FormStartPosition.CenterParent;
            dlg.BackColor = _bg;
            dlg.ForeColor = _textPrimary;
            if (_appIcon != null) try { dlg.Icon = _appIcon; } catch { }

            Label lblTitle = new Label();
            lblTitle.Text = isFirstRun ? "Set Up Your First Profile" : "Host Profiles (Synced to Android)";
            lblTitle.Font = new Font("Segoe UI", 14.5f, FontStyle.Bold);
            lblTitle.ForeColor = _cyan;
            lblTitle.BackColor = Color.Transparent;
            lblTitle.Location = new Point(22, 16);
            lblTitle.Size = new Size(500, 28);

            Label lblSub = new Label();
            lblSub.Text = "Profiles created here sync down to all paired Android phones. Choose who is watching and set G, PG, PG-13, R, or NC-17 limits.";
            lblSub.Font = new Font("Segoe UI", 8.8f);
            lblSub.ForeColor = _textSecondary;
            lblSub.BackColor = Color.Transparent;
            lblSub.Location = new Point(22, 46);
            lblSub.Size = new Size(500, 34);

            FlowLayoutPanel lstPanel = new FlowLayoutPanel();
            lstPanel.Location = new Point(22, 86);
            lstPanel.Size = new Size(500, 232);
            lstPanel.AutoScroll = true;
            lstPanel.FlowDirection = FlowDirection.TopDown;
            lstPanel.WrapContents = false;
            lstPanel.BackColor = _surface;
            lstPanel.Padding = new Padding(6);

            RoundedPanel addCard = new RoundedPanel();
            addCard.Location = new Point(22, 328);
            addCard.Size = new Size(500, 128);
            addCard.BackColor = _surface;
            addCard.CornerRadius = 14;
            addCard.BorderColor = _border;

            Label lblAddHdr = MakeLabel("Add New Profile", 14, 10, _purple);
            lblAddHdr.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            lblAddHdr.BackColor = Color.Transparent;

            Label lblNewName = MakeLabel("Profile Name", 14, 34, _textSecondary);
            lblNewName.BackColor = Color.Transparent;
            TextBox txtNewName = MakeTextBox("", 14, 54, 210, _surfaceAlt, _textPrimary);

            Label lblNewRate = MakeLabel("Max Rating", 238, 34, _textSecondary);
            lblNewRate.BackColor = Color.Transparent;
            ComboBox cmbNewRate = new ComboBox();
            cmbNewRate.Location = new Point(238, 53);
            cmbNewRate.Size = new Size(98, 24);
            cmbNewRate.DropDownStyle = ComboBoxStyle.DropDownList;
            cmbNewRate.BackColor = _surfaceAlt;
            cmbNewRate.ForeColor = _textPrimary;
            cmbNewRate.Items.AddRange(ContentRatingLimits);
            cmbNewRate.SelectedItem = "PG-13";

            CyberPillButton btnQuickPg13 = CreatePillButton("Limit PG-13", _surfaceAlt, _green, 102, 28, 14, _green);
            btnQuickPg13.Location = new Point(348, 51);
            btnQuickPg13.Click += delegate { cmbNewRate.SelectedItem = "PG-13"; };

            CyberPillButton btnCreateProf = CreatePillButton("+ Create & Switch Profile", _green, _bg, 210, 32, 16, _cyan);
            btnCreateProf.GradientStartColor = _green;
            btnCreateProf.GradientEndColor = _cyan;
            btnCreateProf.Location = new Point(14, 86);

            Label lblErr = new Label();
            lblErr.Text = "";
            lblErr.ForeColor = _coral;
            lblErr.BackColor = Color.Transparent;
            lblErr.Font = new Font("Segoe UI", 8.5f);
            lblErr.Location = new Point(236, 92);
            lblErr.Size = new Size(250, 20);

            System.Action rebuildList = null;
            rebuildList = delegate
            {
                lstPanel.Controls.Clear();
                Dictionary<string, object> pPayload = BuildProfilesPayload();
                List<Dictionary<string, object>> profs = pPayload["profiles"] as List<Dictionary<string, object>>;
                string activeId = Convert.ToString(pPayload["activeProfileId"] ?? "");
                if (profs == null) return;

                foreach (Dictionary<string, object> pDict in profs)
                {
                    string pid = Convert.ToString(pDict["id"] ?? "");
                    string pname = Convert.ToString(pDict["name"] ?? "Profile");
                    string pmax = NormalizeProfileMaxRating(Convert.ToString(pDict["maxRating"] ?? "NC-17"), "NC-17");
                    bool isActive = (pid == activeId);

                    RoundedPanel row = new RoundedPanel();
                    row.Size = new Size(468, 62);
                    row.Margin = new Padding(2, 3, 2, 3);
                    row.BackColor = _surfaceAlt;
                    row.CornerRadius = 12;
                    row.BorderColor = isActive ? _cyan : _border;

                    Label rName = new Label();
                    rName.Text = pname + (isActive ? "  (ACTIVE)" : "");
                    rName.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
                    rName.ForeColor = isActive ? _cyan : _textPrimary;
                    rName.BackColor = Color.Transparent;
                    rName.Location = new Point(12, 8);
                    rName.Size = new Size(216, 22);

                    ComboBox cmbRowRate = new ComboBox();
                    cmbRowRate.Location = new Point(12, 32);
                    cmbRowRate.Size = new Size(92, 22);
                    cmbRowRate.DropDownStyle = ComboBoxStyle.DropDownList;
                    cmbRowRate.BackColor = _bg;
                    cmbRowRate.ForeColor = _textPrimary;
                    cmbRowRate.Items.AddRange(ContentRatingLimits);
                    cmbRowRate.SelectedItem = pmax;
                    cmbRowRate.SelectedIndexChanged += delegate
                    {
                        string nextR = cmbRowRate.SelectedItem != null ? cmbRowRate.SelectedItem.ToString() : "NC-17";
                        bool okUpd;
                        Dictionary<string, object> respUpd;
                        UpdateProfile(pid, null, nextR, null, true, out okUpd, out respUpd);
                        rebuildList();
                    };

                    CyberPillButton btnRowPg13 = CreatePillButton("PG-13", pmax == "PG-13" ? _green : _bg, pmax == "PG-13" ? _bg : _green, 64, 26, 13, _green);
                    btnRowPg13.Location = new Point(112, 31);
                    btnRowPg13.Click += delegate
                    {
                        bool okUpd;
                        Dictionary<string, object> respUpd;
                        UpdateProfile(pid, null, "PG-13", null, true, out okUpd, out respUpd);
                        rebuildList();
                    };

                    CyberPillButton btnRowSwitch = CreatePillButton(isActive ? "Active" : "Switch", isActive ? _cyan : _surface, isActive ? _bg : _textPrimary, 78, 30, 15, _cyan);
                    btnRowSwitch.Location = new Point(290, 16);
                    btnRowSwitch.Enabled = !isActive;
                    btnRowSwitch.Click += delegate
                    {
                        bool okSel;
                        Dictionary<string, object> respSel;
                        SelectProfile(pid, out okSel, out respSel);
                        rebuildList();
                    };

                    CyberPillButton btnRowDel = CreatePillButton("Del", _bg, _coral, 56, 30, 15, _border);
                    btnRowDel.Location = new Point(376, 16);
                    btnRowDel.Enabled = profs.Count > 1;
                    btnRowDel.Click += delegate
                    {
                        bool okDel;
                        Dictionary<string, object> respDel;
                        DeleteProfile(pid, out okDel, out respDel);
                        if (!okDel && respDel.ContainsKey("error")) lblErr.Text = Convert.ToString(respDel["error"] ?? "");
                        rebuildList();
                    };

                    row.Controls.Add(rName);
                    row.Controls.Add(cmbRowRate);
                    row.Controls.Add(btnRowPg13);
                    row.Controls.Add(btnRowSwitch);
                    row.Controls.Add(btnRowDel);
                    lstPanel.Controls.Add(row);
                }
            };

            btnCreateProf.Click += delegate
            {
                string nm = txtNewName.Text.Trim();
                string rt = cmbNewRate.SelectedItem != null ? cmbNewRate.SelectedItem.ToString() : "NC-17";
                bool okCrt;
                Dictionary<string, object> respCrt;
                CreateProfile(nm, rt, "", true, out okCrt, out respCrt);
                if (!okCrt)
                {
                    lblErr.Text = respCrt.ContainsKey("error") ? Convert.ToString(respCrt["error"] ?? "") : "Failed to create profile.";
                    return;
                }
                txtNewName.Text = "";
                lblErr.Text = "";
                rebuildList();
            };

            addCard.Controls.Add(lblAddHdr);
            addCard.Controls.Add(lblNewName);
            addCard.Controls.Add(txtNewName);
            addCard.Controls.Add(lblNewRate);
            addCard.Controls.Add(cmbNewRate);
            addCard.Controls.Add(btnQuickPg13);
            addCard.Controls.Add(btnCreateProf);
            addCard.Controls.Add(lblErr);

            CyberPillButton btnDone = CreatePillButton("Done", _cyan, _bg, 120, 36, 18, _cyan);
            btnDone.Location = new Point(402, 470);
            btnDone.Click += delegate
            {
                lock (_syncLock)
                {
                    _state.ProfileSetupCompleted = true;
                    SaveState();
                }
                dlg.Close();
            };

            dlg.FormClosing += delegate
            {
                lock (_syncLock)
                {
                    _state.ProfileSetupCompleted = true;
                    SaveState();
                }
            };

            rebuildList();
            dlg.Controls.Add(lblTitle);
            dlg.Controls.Add(lblSub);
            dlg.Controls.Add(lstPanel);
            dlg.Controls.Add(addCard);
            dlg.Controls.Add(btnDone);
            dlg.ShowDialog(this);
        }

        private static string GenerateSixDigitCode()
        {
            byte[] buf = new byte[4];
            using (RNGCryptoServiceProvider rng = new RNGCryptoServiceProvider())
            {
                rng.GetBytes(buf);
            }
            uint val = BitConverter.ToUInt32(buf, 0) % 1000000U;
            return val.ToString("D6");
        }

        private static string FormatSixDigitCode(string code)
        {
            string s = (code ?? "000000").PadLeft(6, '0');
            if (s.Length > 6) s = s.Substring(0, 6);
            return s.Substring(0, 3) + " " + s.Substring(3, 3);
        }

        private string GetQuickPairUri()
        {
            string lanUrl = GetLanUrl();
            List<string> lanIps = GetAllLocalIpv4Addresses();
            string localIp = lanIps.Count > 0 ? lanIps[0] : "127.0.0.1";
            string code;
            string name;
            int port;
            bool tsEnabled;
            string tsIp;
            lock (_syncLock)
            {
                code = _quickCode;
                name = _state.ServerName;
                port = _state.Port;
                tsEnabled = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
                tsIp = _tailscaleIpv4 ?? "";
            }
            Dictionary<string, object> qrPayload = new Dictionary<string, object>();
            qrPayload["url"] = lanUrl;
            qrPayload["localIp"] = localIp;
            qrPayload["port"] = port;
            qrPayload["code"] = code;
            qrPayload["name"] = name;
            if (tsEnabled && !string.IsNullOrEmpty(tsIp))
            {
                qrPayload["tailscaleIp"] = tsIp;
                qrPayload["remoteIp"] = tsIp;
                qrPayload["remoteUrl"] = GetActiveScheme() + "://" + tsIp + ":" + port;
            }
            return _json.Serialize(qrPayload);
        }

        private void RefreshQuickCode()
        {
            string next = GenerateSixDigitCode();
            lock (_syncLock)
            {
                _quickCode = next;
            }
            UpdateQrAndAddressLabels();
            AppendLog("Generated new 6-digit Easy Login code: " + next);
        }

        private void UpdateQrAndAddressLabels()
        {
            string formatted = FormatSixDigitCode(_quickCode);
            string lanUrl = GetLanUrl();
            string tsUrl = GetTailscaleUrl();
            bool tsEnabled;
            string tsIp;
            bool tsInstalled;
            string tsStatusMsg;
            lock (_syncLock)
            {
                tsEnabled = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
                tsIp = _tailscaleIpv4 ?? "";
                tsInstalled = _tailscaleInstalled;
                tsStatusMsg = _tailscaleStatusMessage ?? "";
            }

            RunOnUi(delegate
            {
                if (_lblQuickCode != null) _lblQuickCode.Text = "Code: " + formatted;
                if (_lblSidebarQuickCode != null) _lblSidebarQuickCode.Text = "Easy Code: " + formatted;
                if (_lblLanUrl != null) _lblLanUrl.Text = "LAN: " + lanUrl;
                if (_lblFoldersTailscaleUrl != null)
                {
                    _lblFoldersTailscaleUrl.Text = tsEnabled && !string.IsNullOrEmpty(tsIp)
                        ? ("Tailscale: " + tsIp + " (" + tsUrl + ")")
                        : (tsEnabled ? ("Tailscale: " + tsStatusMsg) : "Remote Access (Tailscale): Off");
                    _lblFoldersTailscaleUrl.ForeColor = (tsEnabled && !string.IsNullOrEmpty(tsIp)) ? _cyan : _textSecondary;
                }
                if (_lblHomeQuickCode != null) _lblHomeQuickCode.Text = formatted;
                if (_lblHomeLanUrl != null) _lblHomeLanUrl.Text = "LAN: " + lanUrl;
                if (_lblHomeTailscaleUrl != null)
                {
                    if (tsEnabled && !string.IsNullOrEmpty(tsIp))
                    {
                        _lblHomeTailscaleUrl.Text = "Tailscale: " + tsIp;
                        _lblHomeTailscaleUrl.ForeColor = _green;
                    }
                    else if (tsEnabled)
                    {
                        _lblHomeTailscaleUrl.Text = tsInstalled ? "Tailscale: Connecting..." : "Tailscale: Not Installed";
                        _lblHomeTailscaleUrl.ForeColor = _gold;
                    }
                    else
                    {
                        _lblHomeTailscaleUrl.Text = "Tailscale: Off";
                        _lblHomeTailscaleUrl.ForeColor = _textSecondary;
                    }
                }
                if (_picHomeQr != null)
                {
                    if (_picHomeQr.Image != null) _picHomeQr.Image.Dispose();
                    _picHomeQr.Image = QrEncoder.RenderBitmap(GetQuickPairUri(), 4);
                }
            });
        }

        private void InitializeDesktopAppUi()
        {
            this.Text = "LootStream - Desktop Media Center";
            this.Size = new Size(1220, 800);
            this.MinimumSize = new Size(1080, 640);
            this.BackColor = _bg;
            this.ForeColor = _textPrimary;
            this.Font = new Font("Segoe UI", 9.5f);
            this.StartPosition = FormStartPosition.CenterScreen;
            this.KeyPreview = true;

            _appIcon = CyberUiAssets.CreateLootStreamIcon();
            if (_appIcon != null)
            {
                try { this.Icon = _appIcon; } catch { }
            }

            this.KeyDown += delegate(object s, KeyEventArgs e)
            {
                if (e.KeyCode == Keys.Escape && _isFullscreen)
                {
                    ToggleFullscreen();
                    e.Handled = true;
                }
                else if (e.KeyCode == Keys.Space && _activeTab == AppTab.Theater && !_txtSearch.Focused)
                {
                    TogglePlayPauseCurrent();
                    e.Handled = true;
                }
            };

            BuildTopBar();
            BuildUpdateBanner();
            BuildSidebar();
            BuildMiniPlayerBar();

            _mainContentHost = new AuroraPanel();
            _mainContentHost.Dock = DockStyle.Fill;
            _mainContentHost.BackColor = _bg;
            _mainContentHost.Padding = new Padding(0);

            BuildLibraryPage();
            BuildTheaterPage();
            BuildFoldersPage();
            BuildSettingsPage();

            _mainContentHost.Controls.Add(_libraryPage);
            _mainContentHost.Controls.Add(_theaterPage);
            _mainContentHost.Controls.Add(_foldersPage);
            _mainContentHost.Controls.Add(_settingsPage);

            // Dock order matters in WinForms: Fill first, then sides/top/bottom
            this.Controls.Add(_mainContentHost);
            this.Controls.Add(_miniPlayerBar);
            this.Controls.Add(_sidebar);
            this.Controls.Add(_updateBannerHost);
            this.Controls.Add(_topBar);

            _playbackTimer = new System.Windows.Forms.Timer();
            _playbackTimer.Interval = 400;
            _playbackTimer.Tick += delegate { OnPlaybackTick(); };
            _playbackTimer.Start();

            this.FormClosing += delegate
            {
                try
                {
                    if (_playbackTimer != null) _playbackTimer.Stop();
                    PersistCurrentPlaybackProgress(false);
                    if (_wpfHost != null) _wpfHost.StopPlayback();
                    if (_wmpHost != null) _wmpHost.StopPlayback();
                }
                catch { }
                DisposeCardBitmaps();
                try
                {
                    if (_networkChangedHandler != null) NetworkChange.NetworkAddressChanged -= _networkChangedHandler;
                }
                catch { }
                StopServer();
                SaveState();
            };
        }

        private void BuildTopBar()
        {
            _topBar = new DoubleBufferedPanel();
            _topBar.Dock = DockStyle.Top;
            _topBar.Height = 64;
            _topBar.BackColor = _sidebarBg;
            _topBar.Padding = new Padding(14, 10, 16, 10);
            _topBar.Paint += delegate(object s, PaintEventArgs e)
            {
                using (Pen hairline = new Pen(Color.FromArgb(25, 35, 58), 1f))
                {
                    e.Graphics.DrawLine(hairline, 0, _topBar.Height - 1, _topBar.Width, _topBar.Height - 1);
                }
            };

            Panel brandPanel = new DoubleBufferedPanel();
            brandPanel.Dock = DockStyle.Left;
            brandPanel.Width = 208;
            brandPanel.BackColor = _sidebarBg;

            Panel logoBox = new DoubleBufferedPanel();
            logoBox.Size = new Size(34, 34);
            logoBox.Location = new Point(2, 5);
            logoBox.BackColor = _sidebarBg;
            logoBox.Paint += delegate(object s, PaintEventArgs e)
            {
                CyberUiAssets.DrawLootStreamMark(e.Graphics, new RectangleF(0f, 0f, logoBox.Width, logoBox.Height));
            };

            Label lblBrand = new Label();
            lblBrand.Text = "LootStream";
            lblBrand.Font = new Font("Segoe UI", 13f, FontStyle.Bold);
            lblBrand.ForeColor = _textPrimary;
            lblBrand.BackColor = Color.Transparent;
            lblBrand.Location = new Point(44, 2);
            lblBrand.AutoSize = true;

            Label lblTag = new Label();
            lblTag.Text = "Cinema Studio  v" + SelfInstaller.AppVersion;
            lblTag.Font = new Font("Segoe UI", 8f, FontStyle.Bold);
            lblTag.ForeColor = _cyan;
            lblTag.BackColor = Color.Transparent;
            lblTag.Location = new Point(45, 25);
            lblTag.AutoSize = true;

            brandPanel.Controls.Add(logoBox);
            brandPanel.Controls.Add(lblBrand);
            brandPanel.Controls.Add(lblTag);

            FlowLayoutPanel rightActions = new FlowLayoutPanel();
            rightActions.Dock = DockStyle.Right;
            rightActions.AutoSize = true;
            rightActions.WrapContents = false;
            rightActions.FlowDirection = FlowDirection.LeftToRight;
            rightActions.BackColor = _sidebarBg;
            rightActions.Padding = new Padding(8, 4, 0, 0);

            _btnProfileTop = CreatePillButton("Main · NC-17", _surface, _cyan, 134, 34, 17, _border);
            _btnProfileTop.Margin = new Padding(0, 0, 8, 0);
            _btnProfileTop.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            _btnProfileTop.Click += delegate { ShowProfilesDialog(false); };

            _btnUpdatesTop = CreatePillButton("Updates v" + SelfInstaller.AppVersion, _surface, _cyan, 114, 34, 17, _border);
            _btnUpdatesTop.Margin = new Padding(0, 0, 8, 0);
            _btnUpdatesTop.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            _btnUpdatesTop.Click += delegate
            {
                bool hasAvail;
                lock (_updateCheckLock) { hasAvail = _updateAvailable; }
                lock (_syncLock) { _state.DismissedUpdateStamp = ""; SaveState(); }
                if (hasAvail)
                {
                    RefreshUpdateUi();
                    SwitchTab(AppTab.Settings);
                }
                else
                {
                    TriggerBackgroundUpdateCheck(true, 0);
                }
            };

            CyberPillButton btnAutoMatchTop = CreatePillButton("Match Art", _surface, _purple, 94, 34, 17, _border);
            btnAutoMatchTop.Margin = new Padding(0, 0, 8, 0);
            btnAutoMatchTop.Click += delegate
            {
                TriggerBackgroundEnrichment(false);
            };

            CyberPillButton btnRescanTop = CreatePillButton("Rescan", _surface, _textPrimary, 78, 34, 17, _border);
            btnRescanTop.Margin = new Padding(0, 0, 8, 0);
            btnRescanTop.Click += delegate
            {
                RescanLibrary();
                RenderActiveTab();
            };

            CyberPillButton btnWebTop = CreatePillButton("Website", _surface, _sky, 86, 34, 17, Color.FromArgb(30, 82, 120));
            btnWebTop.Margin = new Padding(0, 0, 8, 0);
            btnWebTop.LeftGlyph = "theater";
            btnWebTop.Click += delegate
            {
                OpenCurrentInWebTheater();
            };

            CyberPillButton btnAddTop = CreatePillButton("+ Folder", _surface, _textPrimary, 86, 34, 17, _border);
            btnAddTop.Margin = new Padding(0, 0, 8, 0);
            btnAddTop.Click += delegate
            {
                AddFolder();
                RenderActiveTab();
            };

            CyberPillButton btnQrTop = CreatePillButton("Pair QR", _green, _bg, 94, 34, 17, _cyan);
            btnQrTop.GradientStartColor = _green;
            btnQrTop.GradientEndColor = _cyan;
            btnQrTop.LeftGlyph = "qr";
            btnQrTop.Margin = new Padding(0);
            btnQrTop.Font = new Font("Segoe UI", 8.8f, FontStyle.Bold);
            btnQrTop.Click += delegate { ShowQrLoginDialog(); };

            rightActions.Controls.Add(_btnProfileTop);
            rightActions.Controls.Add(_btnUpdatesTop);
            rightActions.Controls.Add(btnAutoMatchTop);
            rightActions.Controls.Add(btnRescanTop);
            rightActions.Controls.Add(btnWebTop);
            rightActions.Controls.Add(btnAddTop);
            rightActions.Controls.Add(btnQrTop);

            Panel searchHost = new DoubleBufferedPanel();
            searchHost.Dock = DockStyle.Fill;
            searchHost.BackColor = _sidebarBg;
            searchHost.Padding = new Padding(8, 3, 12, 3);

            RoundedPanel searchWrap = new RoundedPanel();
            searchWrap.Dock = DockStyle.Fill;
            searchWrap.BackColor = _surface;
            searchWrap.CornerRadius = 18;
            searchWrap.BorderColor = _border;

            Panel searchGlyph = new DoubleBufferedPanel();
            searchGlyph.Size = new Size(34, 36);
            searchGlyph.Dock = DockStyle.Left;
            searchGlyph.BackColor = _surface;
            searchGlyph.Paint += delegate(object s, PaintEventArgs e)
            {
                CyberUiAssets.DrawVectorGlyph(e.Graphics, "search", new RectangleF(12f, 11f, 14f, 14f), _textSecondary);
            };

            CyberPillButton btnClearSearch = CreatePillButton("X", _surface, _textSecondary, 30, 32, 16, Color.Transparent);
            btnClearSearch.Dock = DockStyle.Right;
            btnClearSearch.Click += delegate
            {
                _txtSearch.Text = "";
                _searchQuery = "";
            };

            Panel txtPad = new Panel();
            txtPad.Dock = DockStyle.Fill;
            txtPad.BackColor = _surface;
            txtPad.Padding = new Padding(2, 9, 4, 6);

            _txtSearch = new TextBox();
            _txtSearch.Dock = DockStyle.Fill;
            _txtSearch.BackColor = _surface;
            _txtSearch.ForeColor = _textPrimary;
            _txtSearch.BorderStyle = BorderStyle.None;
            _txtSearch.Font = new Font("Segoe UI", 10f);
            _txtSearch.TextChanged += delegate
            {
                _searchQuery = (_txtSearch.Text ?? "").Trim();
                if (_activeTab == AppTab.Home || _activeTab == AppTab.Movies || _activeTab == AppTab.TvShows || _activeTab == AppTab.Games || _activeTab == AppTab.Music)
                {
                    RenderActiveTab();
                }
            };

            txtPad.Controls.Add(_txtSearch);
            searchWrap.Controls.Add(txtPad);
            searchWrap.Controls.Add(btnClearSearch);
            searchWrap.Controls.Add(searchGlyph);
            searchHost.Controls.Add(searchWrap);

            // Dock Fill first, then Right and Left so edges reserve space cleanly without overlap
            _topBar.Controls.Add(searchHost);
            _topBar.Controls.Add(rightActions);
            _topBar.Controls.Add(brandPanel);
        }

        private void BuildUpdateBanner()
        {
            _updateBannerHost = new AuroraPanel();
            _updateBannerHost.Dock = DockStyle.Top;
            _updateBannerHost.Height = 56;
            _updateBannerHost.BackColor = _bg;
            _updateBannerHost.Padding = new Padding(14, 6, 16, 4);
            _updateBannerHost.Visible = false;

            RoundedPanel bannerCard = new RoundedPanel();
            bannerCard.Dock = DockStyle.Fill;
            bannerCard.BackColor = Color.FromArgb(14, 30, 42);
            bannerCard.LeftAccentColor = _green;
            bannerCard.LeftAccentWidth = 4;
            bannerCard.CornerRadius = 12;
            bannerCard.BorderColor = Color.FromArgb(24, 118, 86);

            _lblUpdateBannerTitle = new Label();
            _lblUpdateBannerTitle.Text = "GitHub Update Available";
            _lblUpdateBannerTitle.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            _lblUpdateBannerTitle.ForeColor = _green;
            _lblUpdateBannerTitle.BackColor = Color.Transparent;
            _lblUpdateBannerTitle.Location = new Point(16, 5);
            _lblUpdateBannerTitle.Size = new Size(760, 18);
            _lblUpdateBannerTitle.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            _lblUpdateBannerSub = new Label();
            _lblUpdateBannerSub.Text = "A newer LootStream Host release is ready on GitHub.";
            _lblUpdateBannerSub.Font = new Font("Segoe UI", 8.3f);
            _lblUpdateBannerSub.ForeColor = _textSecondary;
            _lblUpdateBannerSub.BackColor = Color.Transparent;
            _lblUpdateBannerSub.Location = new Point(16, 24);
            _lblUpdateBannerSub.Size = new Size(760, 16);
            _lblUpdateBannerSub.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            CyberPillButton btnInstallBanner = CreatePillButton("Download & Install", _green, _bg, 150, 30, 15, _cyan);
            btnInstallBanner.GradientStartColor = _green;
            btnInstallBanner.GradientEndColor = _cyan;
            btnInstallBanner.Location = new Point(794, 8);
            btnInstallBanner.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnInstallBanner.Click += delegate { InstallGitHubUpdateAsync(); };

            CyberPillButton btnNotesBanner = CreatePillButton("Release Notes", _surfaceAlt, _textPrimary, 108, 30, 15, _border);
            btnNotesBanner.Location = new Point(952, 8);
            btnNotesBanner.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnNotesBanner.Click += delegate { OpenGitHubReleasePage(); };

            CyberPillButton btnDismissBanner = CreatePillButton("Dismiss", _surfaceAlt, _textSecondary, 82, 30, 15, _border);
            btnDismissBanner.Location = new Point(1068, 8);
            btnDismissBanner.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnDismissBanner.Click += delegate { DismissAvailableUpdate(); };

            bannerCard.Controls.Add(_lblUpdateBannerTitle);
            bannerCard.Controls.Add(_lblUpdateBannerSub);
            bannerCard.Controls.Add(btnInstallBanner);
            bannerCard.Controls.Add(btnNotesBanner);
            bannerCard.Controls.Add(btnDismissBanner);
            _updateBannerHost.Controls.Add(bannerCard);
        }

        private void BuildSidebar()
        {
            _sidebar = new DoubleBufferedPanel();
            _sidebar.Dock = DockStyle.Left;
            _sidebar.Width = 222;
            _sidebar.BackColor = _sidebarBg;
            _sidebar.Paint += delegate(object s, PaintEventArgs e)
            {
                using (Pen hairline = new Pen(Color.FromArgb(25, 35, 58), 1f))
                {
                    e.Graphics.DrawLine(hairline, _sidebar.Width - 1, 0, _sidebar.Width - 1, _sidebar.Height);
                }
            };

            Label lblBrowse = new Label();
            lblBrowse.Text = "BROWSE";
            lblBrowse.Font = new Font("Segoe UI", 7.8f, FontStyle.Bold);
            lblBrowse.ForeColor = Color.FromArgb(100, 116, 139);
            lblBrowse.BackColor = Color.Transparent;
            lblBrowse.Location = new Point(18, 16);
            lblBrowse.AutoSize = true;
            _sidebar.Controls.Add(lblBrowse);

            _navHome = CreateSidebarButton("Home", "home", 38, delegate { SwitchTab(AppTab.Home); });
            _navMovies = CreateSidebarButton("Movies", "movie", 80, delegate { SwitchTab(AppTab.Movies); });
            _navTv = CreateSidebarButton("TV Shows", "tv", 122, delegate { SwitchTab(AppTab.TvShows); });
            _navGames = CreateSidebarButton("Games", "game", 164, delegate { SwitchTab(AppTab.Games); });
            _navMusic = CreateSidebarButton("Music", "music", 206, delegate { SwitchTab(AppTab.Music); });

            Label lblStudio = new Label();
            lblStudio.Text = "STUDIO & HOST";
            lblStudio.Font = new Font("Segoe UI", 7.8f, FontStyle.Bold);
            lblStudio.ForeColor = Color.FromArgb(100, 116, 139);
            lblStudio.BackColor = Color.Transparent;
            lblStudio.Location = new Point(18, 260);
            lblStudio.AutoSize = true;
            _sidebar.Controls.Add(lblStudio);

            _navTheater = CreateSidebarButton("Theater Player", "theater", 282, delegate { SwitchTab(AppTab.Theater); });
            _navFolders = CreateSidebarButton("Folders & Pairing", "folder", 324, delegate { SwitchTab(AppTab.Folders); });
            _navSettings = CreateSidebarButton("Settings", "settings", 366, delegate { SwitchTab(AppTab.Settings); });

            _sidebar.Controls.Add(_navHome);
            _sidebar.Controls.Add(_navMovies);
            _sidebar.Controls.Add(_navTv);
            _sidebar.Controls.Add(_navGames);
            _sidebar.Controls.Add(_navMusic);
            _sidebar.Controls.Add(_navTheater);
            _sidebar.Controls.Add(_navFolders);
            _sidebar.Controls.Add(_navSettings);

            // Compact Bottom Android Wi-Fi Pairing Card
            RoundedPanel sideCard = new RoundedPanel();
            sideCard.Size = new Size(196, 134);
            sideCard.Location = new Point(13, 502);
            sideCard.Anchor = AnchorStyles.Bottom | AnchorStyles.Left;
            sideCard.BackColor = _surface;
            sideCard.CornerRadius = 14;
            sideCard.BorderColor = _border;

            Label lblSideHdr = new Label();
            lblSideHdr.Text = "ANDROID WI-FI CODE";
            lblSideHdr.Font = new Font("Segoe UI", 7.5f, FontStyle.Bold);
            lblSideHdr.ForeColor = _textSecondary;
            lblSideHdr.BackColor = Color.Transparent;
            lblSideHdr.Location = new Point(12, 10);
            lblSideHdr.AutoSize = true;

            _lblSidebarQuickCode = new Label();
            _lblSidebarQuickCode.Text = "Code: " + FormatSixDigitCode(_quickCode);
            _lblSidebarQuickCode.Font = new Font("Consolas", 11.5f, FontStyle.Bold);
            _lblSidebarQuickCode.ForeColor = _green;
            _lblSidebarQuickCode.BackColor = Color.Transparent;
            _lblSidebarQuickCode.Location = new Point(12, 30);
            _lblSidebarQuickCode.Size = new Size(172, 22);

            _btnLanStatus = CreatePillButton("OFFLINE", _surfaceAlt, _textSecondary, 172, 24, 12, _border);
            _btnLanStatus.Location = new Point(12, 58);
            _btnLanStatus.Font = new Font("Consolas", 7.5f, FontStyle.Bold);
            _btnLanStatus.Click += delegate
            {
                try
                {
                    string u = GetLanUrl();
                    Clipboard.SetText(u);
                    AppendLog("Copied LAN URL: " + u);
                }
                catch { }
            };

            CyberPillButton btnSideQr = CreatePillButton("Show QR Code", _cyan, _bg, 172, 30, 15, _cyan);
            btnSideQr.GradientStartColor = _green;
            btnSideQr.GradientEndColor = _cyan;
            btnSideQr.LeftGlyph = "qr";
            btnSideQr.Location = new Point(12, 92);
            btnSideQr.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            btnSideQr.Click += delegate { ShowQrLoginDialog(); };

            sideCard.Controls.Add(lblSideHdr);
            sideCard.Controls.Add(_lblSidebarQuickCode);
            sideCard.Controls.Add(_btnLanStatus);
            sideCard.Controls.Add(btnSideQr);
            _sidebar.Controls.Add(sideCard);
        }

        private Button CreateSidebarButton(string text, string glyphKind, int y, EventHandler onClick)
        {
            CyberPillButton btn = new CyberPillButton();
            btn.Text = text;
            btn.LeftGlyph = glyphKind;
            btn.Location = new Point(12, y);
            btn.Size = new Size(196, 38);
            btn.CornerRadius = 11;
            btn.LeftAlignedText = true;
            btn.PillBorderColor = Color.Transparent;
            btn.BackColor = _sidebarBg;
            btn.ForeColor = _textSecondary;
            btn.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            btn.Click += onClick;
            return btn;
        }

        private CyberPillButton CreatePillButton(string text, Color back, Color fore, int width, int height, int radius, Color border)
        {
            CyberPillButton btn = new CyberPillButton();
            btn.Text = text;
            btn.Size = new Size(width, height);
            btn.CornerRadius = radius;
            btn.PillBorderColor = border;
            btn.BackColor = back;
            btn.ForeColor = fore;
            btn.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
            return btn;
        }

        private Button CreateCyberButton(string text, Color back, Color fore, int width, int height)
        {
            return CreatePillButton(text, back, fore, width, height, Math.Min(16, height / 2), Color.Transparent);
        }

        private void BuildMiniPlayerBar()
        {
            _miniPlayerBar = new DoubleBufferedPanel();
            _miniPlayerBar.Dock = DockStyle.Bottom;
            _miniPlayerBar.Height = 62;
            _miniPlayerBar.BackColor = _sidebarBg;
            _miniPlayerBar.Padding = new Padding(14, 6, 16, 8);
            _miniPlayerBar.Visible = false;

            RoundedPanel miniInner = new RoundedPanel();
            miniInner.Dock = DockStyle.Fill;
            miniInner.BackColor = _surface;
            miniInner.LeftAccentColor = _green;
            miniInner.LeftAccentWidth = 4;
            miniInner.CornerRadius = 12;
            miniInner.BorderColor = _border;

            _lblMiniNowPlaying = new Label();
            _lblMiniNowPlaying.Text = "Not playing";
            _lblMiniNowPlaying.Font = new Font("Segoe UI", 10f, FontStyle.Bold);
            _lblMiniNowPlaying.ForeColor = _textPrimary;
            _lblMiniNowPlaying.BackColor = Color.Transparent;
            _lblMiniNowPlaying.Location = new Point(16, 12);
            _lblMiniNowPlaying.Size = new Size(560, 24);
            _lblMiniNowPlaying.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            _btnMiniPlayPause = CreateCyberButton("Pause", _cyan, _bg, 84, 30);
            _btnMiniPlayPause.Location = new Point(860, 9);
            _btnMiniPlayPause.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _btnMiniPlayPause.Click += delegate { TogglePlayPauseCurrent(); };

            Button btnMiniStop = CreatePillButton("Stop", _surfaceAlt, _textPrimary, 72, 30, 15, _border);
            btnMiniStop.Location = new Point(952, 9);
            btnMiniStop.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnMiniStop.Click += delegate { StopCurrentPlayback(); };

            CyberPillButton btnMiniOpen = CreatePillButton("Open Theater", _purple, Color.White, 124, 30, 15, Color.Transparent);
            btnMiniOpen.GradientStartColor = _purple;
            btnMiniOpen.GradientEndColor = _indigo;
            btnMiniOpen.Location = new Point(1032, 9);
            btnMiniOpen.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnMiniOpen.Click += delegate { SwitchTab(AppTab.Theater); };

            miniInner.Controls.Add(_lblMiniNowPlaying);
            miniInner.Controls.Add(_btnMiniPlayPause);
            miniInner.Controls.Add(btnMiniStop);
            miniInner.Controls.Add(btnMiniOpen);
            _miniPlayerBar.Controls.Add(miniInner);
        }

        private void BuildLibraryPage()
        {
            _libraryPage = new AuroraPanel();
            _libraryPage.Dock = DockStyle.Fill;
            _libraryPage.BackColor = _bg;
            _libraryPage.AutoScroll = true;

            Panel headerArea = new AuroraPanel();
            headerArea.Dock = DockStyle.Top;
            headerArea.Height = 68;
            headerArea.BackColor = _bg;
            headerArea.Padding = new Padding(18, 12, 18, 4);

            _lblPageHeading = new Label();
            _lblPageHeading.Text = "Home";
            _lblPageHeading.Font = new Font("Segoe UI", 17.5f, FontStyle.Bold);
            _lblPageHeading.ForeColor = _textPrimary;
            _lblPageHeading.BackColor = Color.Transparent;
            _lblPageHeading.Location = new Point(18, 8);
            _lblPageHeading.AutoSize = true;

            _lblPageSubheading = new Label();
            _lblPageSubheading.Text = "";
            _lblPageSubheading.Font = new Font("Segoe UI", 9f);
            _lblPageSubheading.ForeColor = _textSecondary;
            _lblPageSubheading.BackColor = Color.Transparent;
            _lblPageSubheading.Location = new Point(19, 41);
            _lblPageSubheading.AutoSize = true;

            _filterBar = new AuroraPanel();
            _filterBar.Size = new Size(444, 36);
            _filterBar.Location = new Point(500, 16);
            _filterBar.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _filterBar.BackColor = _bg;

            _btnFilterAll = CreatePillButton("All", _cyan, _bg, 76, 32, 16, _cyan);
            _btnFilterAll.Location = new Point(0, 2);
            _btnFilterAll.Click += delegate { _libraryFilter = "ALL"; RenderActiveTab(); };

            _btnFilterFav = CreatePillButton("Favorites", _surface, _gold, 98, 32, 16, _border);
            _btnFilterFav.Location = new Point(84, 2);
            _btnFilterFav.Click += delegate { _libraryFilter = "FAV"; RenderActiveTab(); };

            _btnFilterUnwatched = CreatePillButton("Unwatched", _surface, _purple, 104, 32, 16, _border);
            _btnFilterUnwatched.Location = new Point(190, 2);
            _btnFilterUnwatched.Click += delegate { _libraryFilter = "UNWATCHED"; RenderActiveTab(); };

            _btnFilterNeedsMeta = CreatePillButton("Needs Metadata", _surface, _coral, 134, 32, 16, _border);
            _btnFilterNeedsMeta.Location = new Point(302, 2);
            _btnFilterNeedsMeta.Click += delegate { _libraryFilter = "NEEDSMETA"; RenderActiveTab(); };

            _filterBar.Controls.Add(_btnFilterAll);
            _filterBar.Controls.Add(_btnFilterFav);
            _filterBar.Controls.Add(_btnFilterUnwatched);
            _filterBar.Controls.Add(_btnFilterNeedsMeta);

            headerArea.Controls.Add(_lblPageHeading);
            headerArea.Controls.Add(_lblPageSubheading);
            headerArea.Controls.Add(_filterBar);

            _mediaGrid = new AuroraFlowLayoutPanel();
            _mediaGrid.Dock = DockStyle.Fill;
            _mediaGrid.AutoScroll = true;
            _mediaGrid.BackColor = _bg;
            _mediaGrid.Padding = new Padding(14, 6, 18, 22);
            _mediaGrid.WrapContents = true;

            _libraryPage.Controls.Add(_mediaGrid);
            _libraryPage.Controls.Add(headerArea);
        }

        private void BuildTheaterPage()
        {
            _theaterPage = new AuroraPanel();
            _theaterPage.Dock = DockStyle.Fill;
            _theaterPage.BackColor = _bg;
            _theaterPage.Visible = false;

            // Theater Top Overlay Bar
            Panel theaterTop = new DoubleBufferedPanel();
            theaterTop.Dock = DockStyle.Top;
            theaterTop.Height = 58;
            theaterTop.BackColor = _sidebarBg;
            theaterTop.Paint += delegate(object s, PaintEventArgs e)
            {
                using (Pen hairline = new Pen(_border, 1f))
                {
                    e.Graphics.DrawLine(hairline, 0, theaterTop.Height - 1, theaterTop.Width, theaterTop.Height - 1);
                }
            };

            Button btnBack = CreatePillButton("< Library", _surface, _textPrimary, 96, 32, 16, _border);
            btnBack.Location = new Point(16, 13);
            btnBack.Click += delegate
            {
                if (_isFullscreen) ToggleFullscreen();
                SwitchTab(AppTab.Home);
            };

            _lblTheaterTitle = new Label();
            _lblTheaterTitle.Text = "Select any Movie, TV Show, or Music track to play";
            _lblTheaterTitle.Font = new Font("Segoe UI", 11.5f, FontStyle.Bold);
            _lblTheaterTitle.ForeColor = _textPrimary;
            _lblTheaterTitle.BackColor = Color.Transparent;
            _lblTheaterTitle.Location = new Point(124, 9);
            _lblTheaterTitle.Size = new Size(460, 22);
            _lblTheaterTitle.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            _lblTheaterSub = new Label();
            _lblTheaterSub.Text = "Built-in Desktop Media Player";
            _lblTheaterSub.Font = new Font("Segoe UI", 8.5f);
            _lblTheaterSub.ForeColor = _cyan;
            _lblTheaterSub.BackColor = Color.Transparent;
            _lblTheaterSub.Location = new Point(125, 32);
            _lblTheaterSub.Size = new Size(460, 18);
            _lblTheaterSub.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            _btnTheaterFav = CreatePillButton("Favorite", _surface, _textPrimary, 92, 32, 16, _border);
            _btnTheaterFav.Location = new Point(530, 13);
            _btnTheaterFav.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _btnTheaterFav.Click += delegate
            {
                if (_currentItem != null)
                {
                    ToggleFavoriteItem(_currentItem.Id);
                    UpdateTheaterActionBadges();
                }
            };

            _btnTheaterWatched = CreatePillButton("Watched", _surface, _textPrimary, 92, 32, 16, _border);
            _btnTheaterWatched.Location = new Point(628, 13);
            _btnTheaterWatched.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _btnTheaterWatched.Click += delegate
            {
                if (_currentItem != null)
                {
                    ToggleWatchedItem(_currentItem.Id);
                    UpdateTheaterActionBadges();
                }
            };

            CyberPillButton btnWebTheater = CreatePillButton("Web Player", _surface, _sky, 114, 32, 16, _border);
            btnWebTheater.LeftGlyph = "theater";
            btnWebTheater.Location = new Point(726, 13);
            btnWebTheater.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnWebTheater.Click += delegate { OpenCurrentInWebTheater(); };

            _btnTheaterFullscreen = CreatePillButton("Fullscreen", _cyan, _bg, 112, 32, 16, _cyan);
            _btnTheaterFullscreen.GradientStartColor = _green;
            _btnTheaterFullscreen.GradientEndColor = _cyan;
            _btnTheaterFullscreen.Location = new Point(848, 13);
            _btnTheaterFullscreen.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _btnTheaterFullscreen.Click += delegate { ToggleFullscreen(); };

            theaterTop.Controls.Add(btnBack);
            theaterTop.Controls.Add(_lblTheaterTitle);
            theaterTop.Controls.Add(_lblTheaterSub);
            theaterTop.Controls.Add(_btnTheaterFav);
            theaterTop.Controls.Add(_btnTheaterWatched);
            theaterTop.Controls.Add(btnWebTheater);
            theaterTop.Controls.Add(_btnTheaterFullscreen);

            // Theater Bottom Controls with Custom GDI+ CinemaSlider
            Panel theaterBottom = new DoubleBufferedPanel();
            theaterBottom.Dock = DockStyle.Bottom;
            theaterBottom.Height = 96;
            theaterBottom.BackColor = _sidebarBg;
            theaterBottom.Paint += delegate(object s, PaintEventArgs e)
            {
                using (Pen hairline = new Pen(_border, 1f))
                {
                    e.Graphics.DrawLine(hairline, 0, 0, theaterBottom.Width, 0);
                }
            };

            _seekBar = new CinemaSlider();
            _seekBar.Location = new Point(16, 10);
            _seekBar.Size = new Size(850, 26);
            _seekBar.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            _seekBar.Minimum = 0;
            _seekBar.Maximum = 1000;
            _seekBar.MouseDown += delegate { _isSeekingDrag = true; };
            _seekBar.MouseUp += delegate
            {
                _isSeekingDrag = false;
                SeekFromTrackBar();
            };

            _lblTheaterTime = new Label();
            _lblTheaterTime.Text = "0:00 / 0:00";
            _lblTheaterTime.Font = new Font("Consolas", 9.5f, FontStyle.Bold);
            _lblTheaterTime.ForeColor = _textSecondary;
            _lblTheaterTime.BackColor = Color.Transparent;
            _lblTheaterTime.TextAlign = ContentAlignment.MiddleRight;
            _lblTheaterTime.Location = new Point(874, 12);
            _lblTheaterTime.Size = new Size(106, 22);
            _lblTheaterTime.Anchor = AnchorStyles.Top | AnchorStyles.Right;

            Button btnPrev = CreatePillButton("|< Prev", _surface, _textPrimary, 78, 34, 17, _border);
            btnPrev.Location = new Point(18, 46);
            btnPrev.Click += delegate { PlayAdjacentItem(-1); };

            Button btnRew = CreatePillButton("-10s", _surface, _textPrimary, 60, 34, 17, _border);
            btnRew.Location = new Point(104, 46);
            btnRew.Click += delegate { SeekRelative(-10.0); };

            CyberPillButton playBtn = CreatePillButton("Play", _green, _bg, 112, 34, 17, _cyan);
            playBtn.GradientStartColor = _green;
            playBtn.GradientEndColor = _cyan;
            playBtn.LeftGlyph = "play";
            playBtn.Location = new Point(172, 46);
            playBtn.Click += delegate { TogglePlayPauseCurrent(); };
            _btnTheaterPlayPause = playBtn;

            Button btnFwd = CreatePillButton("+10s", _surface, _textPrimary, 60, 34, 17, _border);
            btnFwd.Location = new Point(292, 46);
            btnFwd.Click += delegate { SeekRelative(10.0); };

            Button btnNext = CreatePillButton("Next >|", _surface, _textPrimary, 78, 34, 17, _border);
            btnNext.Location = new Point(360, 46);
            btnNext.Click += delegate { PlayAdjacentItem(1); };

            Button btnStop = CreatePillButton("Stop", _surface, _coral, 78, 34, 17, _border);
            btnStop.Location = new Point(446, 46);
            btnStop.Click += delegate { StopCurrentPlayback(); };

            _btnTheaterMute = CreatePillButton("Vol", _surface, _cyan, 58, 34, 17, _border);
            _btnTheaterMute.Location = new Point(772, 46);
            _btnTheaterMute.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _btnTheaterMute.Click += delegate
            {
                _isMuted = !_isMuted;
                if (_wpfHost != null) _wpfHost.SetMute(_isMuted);
                if (_wmpHost != null) _wmpHost.SetMute(_isMuted);
                _btnTheaterMute.Text = _isMuted ? "Muted" : "Vol";
                _btnTheaterMute.ForeColor = _isMuted ? _coral : _cyan;
            };

            _volumeBar = new CinemaSlider();
            _volumeBar.Location = new Point(838, 50);
            _volumeBar.Size = new Size(138, 26);
            _volumeBar.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _volumeBar.Minimum = 0;
            _volumeBar.Maximum = 100;
            _volumeBar.Value = 85;
            _volumeBar.FillStartColor = _purple;
            _volumeBar.FillEndColor = _cyan;
            _volumeBar.Scroll += delegate
            {
                if (_wpfHost != null) _wpfHost.SetVolume(_volumeBar.Value);
                if (_wmpHost != null) _wmpHost.SetVolume(_volumeBar.Value);
            };

            theaterBottom.Controls.Add(_seekBar);
            theaterBottom.Controls.Add(_lblTheaterTime);
            theaterBottom.Controls.Add(btnPrev);
            theaterBottom.Controls.Add(btnRew);
            theaterBottom.Controls.Add(_btnTheaterPlayPause);
            theaterBottom.Controls.Add(btnFwd);
            theaterBottom.Controls.Add(btnNext);
            theaterBottom.Controls.Add(btnStop);
            theaterBottom.Controls.Add(_btnTheaterMute);
            theaterBottom.Controls.Add(_volumeBar);

            // Center Video + Audio Stage
            _theaterVideoFrame = new Panel();
            _theaterVideoFrame.Dock = DockStyle.Fill;
            _theaterVideoFrame.BackColor = Color.Black;

            _wpfHost = new WpfMediaPlayerHost();
            _wpfHost.Dock = DockStyle.Fill;
            _wpfHost.Visible = false;
            _wpfHost.MediaFailedOccurred += delegate(string errMsg)
            {
                RunOnUi(delegate
                {
                    if (_currentItem != null && _useWpfEngine && !_triedWmpFallbackForCurrent)
                    {
                        _triedWmpFallbackForCurrent = true;
                        AppendLog("Built-in Media Foundation decoder fallback -> trying Legacy WMP: " + errMsg);
                        TryFallbackToLegacyWmp();
                    }
                });
            };

            _wmpHost = new WmpPlayerHost();
            _wmpHost.Dock = DockStyle.Fill;
            _wmpHost.Visible = false;

            _theaterVideoFrame.Controls.Add(_wpfHost);
            _theaterVideoFrame.Controls.Add(_wmpHost);

            // Music Cover Stage overlay (shown during AUDIO playback cleanly above hidden video frame)
            _audioStagePanel = new AuroraPanel();
            _audioStagePanel.Dock = DockStyle.Fill;
            _audioStagePanel.BackColor = _bg;
            _audioStagePanel.Visible = false;

            RoundedPanel audioArtFrame = new RoundedPanel();
            audioArtFrame.Size = new Size(276, 276);
            audioArtFrame.Location = new Point(352, 82);
            audioArtFrame.Anchor = AnchorStyles.None;
            audioArtFrame.BackColor = _surface;
            audioArtFrame.CornerRadius = 18;
            audioArtFrame.BorderColor = _border;
            audioArtFrame.ClipToRoundedRegion = true;

            _picAudioArt = new PictureBox();
            _picAudioArt.Dock = DockStyle.Fill;
            _picAudioArt.SizeMode = PictureBoxSizeMode.Zoom;
            _picAudioArt.BackColor = _surface;
            audioArtFrame.Controls.Add(_picAudioArt);

            _lblAudioStageTitle = new Label();
            _lblAudioStageTitle.Font = new Font("Segoe UI", 16f, FontStyle.Bold);
            _lblAudioStageTitle.ForeColor = _textPrimary;
            _lblAudioStageTitle.BackColor = Color.Transparent;
            _lblAudioStageTitle.TextAlign = ContentAlignment.MiddleCenter;
            _lblAudioStageTitle.Location = new Point(140, 372);
            _lblAudioStageTitle.Size = new Size(700, 34);
            _lblAudioStageTitle.Anchor = AnchorStyles.None;

            _lblAudioStageSub = new Label();
            _lblAudioStageSub.Font = new Font("Segoe UI", 10.5f);
            _lblAudioStageSub.ForeColor = _green;
            _lblAudioStageSub.BackColor = Color.Transparent;
            _lblAudioStageSub.TextAlign = ContentAlignment.MiddleCenter;
            _lblAudioStageSub.Location = new Point(140, 408);
            _lblAudioStageSub.Size = new Size(700, 24);
            _lblAudioStageSub.Anchor = AnchorStyles.None;

            _audioStagePanel.Controls.Add(audioArtFrame);
            _audioStagePanel.Controls.Add(_lblAudioStageTitle);
            _audioStagePanel.Controls.Add(_lblAudioStageSub);
            _theaterVideoFrame.Controls.Add(_audioStagePanel);

            // External / Web Player Fallback Panel (shown if a codec/container cannot be decoded natively)
            _wmpFallbackPanel = new AuroraPanel();
            _wmpFallbackPanel.Dock = DockStyle.Fill;
            _wmpFallbackPanel.BackColor = _bg;
            _wmpFallbackPanel.Visible = false;

            RoundedPanel fallbackCard = new RoundedPanel();
            fallbackCard.Size = new Size(680, 240);
            fallbackCard.Location = new Point(150, 150);
            fallbackCard.Anchor = AnchorStyles.None;
            fallbackCard.BackColor = _surface;
            fallbackCard.CornerRadius = 18;
            fallbackCard.BorderColor = _border;

            Label lblNoWmp = new Label();
            lblNoWmp.Text = "Built-in Windows decoder could not play this file format directly.\nOpen it in LootStream Website Player or your installed PC player (VLC / Media Player):";
            lblNoWmp.ForeColor = _textPrimary;
            lblNoWmp.BackColor = Color.Transparent;
            lblNoWmp.Font = new Font("Segoe UI", 10.8f);
            lblNoWmp.TextAlign = ContentAlignment.MiddleCenter;
            lblNoWmp.Location = new Point(24, 24);
            lblNoWmp.Size = new Size(632, 56);

            _lblFallbackReason = new Label();
            _lblFallbackReason.Text = "";
            _lblFallbackReason.ForeColor = _gold;
            _lblFallbackReason.BackColor = Color.Transparent;
            _lblFallbackReason.Font = new Font("Segoe UI", 8.5f);
            _lblFallbackReason.TextAlign = ContentAlignment.MiddleCenter;
            _lblFallbackReason.Location = new Point(24, 84);
            _lblFallbackReason.Size = new Size(632, 24);

            CyberPillButton btnOpenWebPlayer = CreatePillButton("Open in Website Player", _cyan, _bg, 214, 40, 20, _cyan);
            btnOpenWebPlayer.GradientStartColor = _green;
            btnOpenWebPlayer.GradientEndColor = _cyan;
            btnOpenWebPlayer.LeftGlyph = "theater";
            btnOpenWebPlayer.Location = new Point(108, 124);
            btnOpenWebPlayer.Click += delegate { OpenCurrentInWebTheater(); };

            Button btnOpenExternal = CreatePillButton("Open in PC Player", _surfaceAlt, _textPrimary, 214, 40, 20, _border);
            btnOpenExternal.Location = new Point(342, 124);
            btnOpenExternal.Click += delegate
            {
                if (_currentItem != null && File.Exists(_currentItem.FilePath))
                {
                    try { Process.Start(new ProcessStartInfo { FileName = _currentItem.FilePath, UseShellExecute = true }); }
                    catch { }
                }
            };

            Button btnRetryBuiltIn = CreatePillButton("Retry Built-in Player", _surfaceAlt, _textSecondary, 184, 34, 17, _border);
            btnRetryBuiltIn.Location = new Point(248, 180);
            btnRetryBuiltIn.Click += delegate
            {
                if (_currentItem != null)
                {
                    PlayMediaItem(_currentItem, _activePlaylist);
                }
            };

            fallbackCard.Controls.Add(lblNoWmp);
            fallbackCard.Controls.Add(_lblFallbackReason);
            fallbackCard.Controls.Add(btnOpenWebPlayer);
            fallbackCard.Controls.Add(btnOpenExternal);
            fallbackCard.Controls.Add(btnRetryBuiltIn);
            _wmpFallbackPanel.Controls.Add(fallbackCard);
            _theaterVideoFrame.Controls.Add(_wmpFallbackPanel);

            _theaterPage.Controls.Add(_theaterVideoFrame);
            _theaterPage.Controls.Add(theaterBottom);
            _theaterPage.Controls.Add(theaterTop);
        }

        private void BuildFoldersPage()
        {
            _foldersPage = new AuroraPanel();
            _foldersPage.Dock = DockStyle.Fill;
            _foldersPage.BackColor = _bg;
            _foldersPage.AutoScroll = true;
            _foldersPage.Padding = new Padding(18, 14, 20, 22);
            _foldersPage.Visible = false;

            Label lblHdr = new Label();
            lblHdr.Text = "Shared Media Folders & Android Pairing";
            lblHdr.Font = new Font("Segoe UI", 17f, FontStyle.Bold);
            lblHdr.ForeColor = _textPrimary;
            lblHdr.BackColor = Color.Transparent;
            lblHdr.Location = new Point(18, 12);
            lblHdr.AutoSize = true;

            CyberPillButton btnOpenSettingsFromFolders = CreatePillButton("Open Settings", _surface, _cyan, 144, 34, 17, _border);
            btnOpenSettingsFromFolders.LeftGlyph = "settings";
            btnOpenSettingsFromFolders.Location = new Point(792, 12);
            btnOpenSettingsFromFolders.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnOpenSettingsFromFolders.Click += delegate { SwitchTab(AppTab.Settings); };

            RoundedPanel pairStrip = new RoundedPanel();
            pairStrip.Location = new Point(18, 54);
            pairStrip.Size = new Size(918, 86);
            pairStrip.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            pairStrip.BackColor = _surface;
            pairStrip.CornerRadius = 14;
            pairStrip.BorderColor = _border;

            _lblQuickCode = new Label();
            _lblQuickCode.Text = "Code: " + FormatSixDigitCode(_quickCode);
            _lblQuickCode.Font = new Font("Consolas", 13.5f, FontStyle.Bold);
            _lblQuickCode.ForeColor = _cyan;
            _lblQuickCode.BackColor = Color.Transparent;
            _lblQuickCode.Location = new Point(18, 16);
            _lblQuickCode.Size = new Size(170, 28);

            _lblLanUrl = new Label();
            _lblLanUrl.Text = "LAN: " + GetLanUrl();
            _lblLanUrl.Font = new Font("Consolas", 10f, FontStyle.Bold);
            _lblLanUrl.ForeColor = _green;
            _lblLanUrl.BackColor = Color.Transparent;
            _lblLanUrl.Location = new Point(196, 16);
            _lblLanUrl.Size = new Size(274, 22);

            _lblFoldersTailscaleUrl = new Label();
            _lblFoldersTailscaleUrl.Text = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value)
                ? ("Tailscale: " + (!string.IsNullOrEmpty(_tailscaleIpv4) ? _tailscaleIpv4 : _tailscaleStatusMessage))
                : "Remote Access (Tailscale): Off";
            _lblFoldersTailscaleUrl.Font = new Font("Consolas", 9.2f, FontStyle.Bold);
            _lblFoldersTailscaleUrl.ForeColor = !string.IsNullOrEmpty(_tailscaleIpv4) ? _cyan : _textSecondary;
            _lblFoldersTailscaleUrl.BackColor = Color.Transparent;
            _lblFoldersTailscaleUrl.Location = new Point(196, 44);
            _lblFoldersTailscaleUrl.Size = new Size(340, 22);

            Button btnNewCode = CreatePillButton("New Code", _surfaceAlt, _cyan, 102, 34, 17, _border);
            btnNewCode.Location = new Point(476, 12);
            btnNewCode.Click += delegate { RefreshQuickCode(); };

            CyberPillButton btnShowQr = CreatePillButton("Show QR Code", _green, _bg, 134, 34, 17, _cyan);
            btnShowQr.GradientStartColor = _green;
            btnShowQr.GradientEndColor = _cyan;
            btnShowQr.LeftGlyph = "qr";
            btnShowQr.Location = new Point(588, 12);
            btnShowQr.Click += delegate { ShowQrLoginDialog(); };

            _lblMediaCount = new Label();
            _lblMediaCount.Text = "0 items";
            _lblMediaCount.Font = new Font("Segoe UI", 10f, FontStyle.Bold);
            _lblMediaCount.ForeColor = _purple;
            _lblMediaCount.BackColor = Color.Transparent;
            _lblMediaCount.TextAlign = ContentAlignment.MiddleRight;
            _lblMediaCount.Location = new Point(756, 18);
            _lblMediaCount.Size = new Size(144, 24);
            _lblMediaCount.Anchor = AnchorStyles.Top | AnchorStyles.Right;

            pairStrip.Controls.Add(_lblQuickCode);
            pairStrip.Controls.Add(_lblLanUrl);
            pairStrip.Controls.Add(_lblFoldersTailscaleUrl);
            pairStrip.Controls.Add(btnNewCode);
            pairStrip.Controls.Add(btnShowQr);
            pairStrip.Controls.Add(_lblMediaCount);

            // Shared Folders + Paired Devices split
            RoundedPanel foldersCard = new RoundedPanel();
            foldersCard.Location = new Point(18, 152);
            foldersCard.Size = new Size(582, 232);
            foldersCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            foldersCard.BackColor = _surface;
            foldersCard.CornerRadius = 14;
            foldersCard.BorderColor = _border;

            Label lblFolders = MakeLabel("Shared Media Folders (Movies, TV Shows, Games, Music)", 18, 14, _textPrimary);
            lblFolders.Font = new Font("Segoe UI", 9.8f, FontStyle.Bold);
            lblFolders.BackColor = Color.Transparent;

            _lstFolders = new ListBox();
            _lstFolders.Location = new Point(18, 40);
            _lstFolders.Size = new Size(414, 174);
            _lstFolders.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right | AnchorStyles.Bottom;
            _lstFolders.BackColor = _surfaceAlt;
            _lstFolders.ForeColor = _textPrimary;
            _lstFolders.BorderStyle = BorderStyle.FixedSingle;
            _lstFolders.Font = new Font("Consolas", 9f);
            RefreshFolderList();

            Button btnAddFolder = CreatePillButton("+ Add Folder", _green, _bg, 126, 34, 17, _cyan);
            btnAddFolder.Location = new Point(442, 40);
            btnAddFolder.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnAddFolder.Click += delegate { AddFolder(); };

            Button btnRemoveFolder = CreatePillButton("Remove Folder", _surfaceAlt, _coral, 126, 34, 17, _border);
            btnRemoveFolder.Location = new Point(442, 82);
            btnRemoveFolder.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnRemoveFolder.Click += delegate { RemoveSelectedFolder(); };

            CyberPillButton btnRescan = CreatePillButton("Rescan Library", _surfaceAlt, _cyan, 126, 34, 17, _border);
            btnRescan.Location = new Point(442, 124);
            btnRescan.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnRescan.Click += delegate { RescanLibrary(); };

            foldersCard.Controls.Add(lblFolders);
            foldersCard.Controls.Add(_lstFolders);
            foldersCard.Controls.Add(btnAddFolder);
            foldersCard.Controls.Add(btnRemoveFolder);
            foldersCard.Controls.Add(btnRescan);

            RoundedPanel pairedCard = new RoundedPanel();
            pairedCard.Location = new Point(612, 152);
            pairedCard.Size = new Size(324, 232);
            pairedCard.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            pairedCard.BackColor = _surface;
            pairedCard.CornerRadius = 14;
            pairedCard.BorderColor = _border;

            Label lblPaired = MakeLabel("Paired Android Devices", 16, 14, _textPrimary);
            lblPaired.Font = new Font("Segoe UI", 9.8f, FontStyle.Bold);
            lblPaired.BackColor = Color.Transparent;

            _lstPairedDevices = new ListBox();
            _lstPairedDevices.Location = new Point(16, 40);
            _lstPairedDevices.Size = new Size(292, 174);
            _lstPairedDevices.BackColor = _surfaceAlt;
            _lstPairedDevices.ForeColor = _textPrimary;
            _lstPairedDevices.BorderStyle = BorderStyle.FixedSingle;
            _lstPairedDevices.Font = new Font("Segoe UI", 9f);
            RefreshPairedDevicesList();

            pairedCard.Controls.Add(lblPaired);
            pairedCard.Controls.Add(_lstPairedDevices);

            Label lblLog = MakeLabel("Server, Playback & Metadata Activity Log", 18, 396, _textSecondary);
            lblLog.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
            lblLog.BackColor = Color.Transparent;
            _txtLog = new TextBox();
            _txtLog.Location = new Point(18, 420);
            _txtLog.Size = new Size(918, 210);
            _txtLog.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right | AnchorStyles.Bottom;
            _txtLog.Multiline = true;
            _txtLog.ReadOnly = true;
            _txtLog.ScrollBars = ScrollBars.Vertical;
            _txtLog.BackColor = _surface;
            _txtLog.ForeColor = _textSecondary;
            _txtLog.BorderStyle = BorderStyle.FixedSingle;
            _txtLog.Font = new Font("Consolas", 8.5f);

            _foldersPage.Controls.Add(lblHdr);
            _foldersPage.Controls.Add(btnOpenSettingsFromFolders);
            _foldersPage.Controls.Add(pairStrip);
            _foldersPage.Controls.Add(foldersCard);
            _foldersPage.Controls.Add(pairedCard);
            _foldersPage.Controls.Add(lblLog);
            _foldersPage.Controls.Add(_txtLog);
        }

        private void BuildSettingsPage()
        {
            _settingsPage = new AuroraPanel();
            _settingsPage.Dock = DockStyle.Fill;
            _settingsPage.BackColor = _bg;
            _settingsPage.AutoScroll = true;
            _settingsPage.Padding = new Padding(18, 14, 20, 28);
            _settingsPage.Visible = false;

            Label lblHdr = new Label();
            lblHdr.Text = "Studio & Server Settings";
            lblHdr.Font = new Font("Segoe UI", 17f, FontStyle.Bold);
            lblHdr.ForeColor = _textPrimary;
            lblHdr.BackColor = Color.Transparent;
            lblHdr.Location = new Point(18, 12);
            lblHdr.AutoSize = true;

            // Card 1: HTTPS / TLS Security
            RoundedPanel httpsCard = new RoundedPanel();
            httpsCard.Location = new Point(18, 52);
            httpsCard.Size = new Size(918, 114);
            httpsCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            httpsCard.BackColor = _surface;
            httpsCard.CornerRadius = 14;
            httpsCard.BorderColor = _border;

            _lblHttpsStatus = new Label();
            _lblHttpsStatus.Text = "HTTPS / TLS Security: HTTP Mode (unencrypted local LAN)";
            _lblHttpsStatus.Font = new Font("Segoe UI", 10f, FontStyle.Bold);
            _lblHttpsStatus.ForeColor = _cyan;
            _lblHttpsStatus.BackColor = Color.Transparent;
            _lblHttpsStatus.Location = new Point(18, 12);
            _lblHttpsStatus.Size = new Size(880, 22);
            _lblHttpsStatus.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            _chkUseHttps = new CheckBox();
            _chkUseHttps.Text = "Enable HTTPS (TLS) for LootStream server, LAN QR pairing && Website Theater";
            _chkUseHttps.Checked = _state.UseHttps;
            _chkUseHttps.ForeColor = _textPrimary;
            _chkUseHttps.BackColor = Color.Transparent;
            _chkUseHttps.Location = new Point(18, 40);
            _chkUseHttps.Size = new Size(560, 24);

            CyberPillButton btnGenHttpsCert = CreatePillButton("Generate Self-Signed Cert (UAC)", _surfaceAlt, _green, 232, 34, 17, _border);
            btnGenHttpsCert.Location = new Point(18, 68);
            btnGenHttpsCert.Click += delegate
            {
                int targetPort = _state.Port;
                int parsedP;
                if (_txtPort != null && int.TryParse(_txtPort.Text.Trim(), out parsedP) && parsedP >= 1024 && parsedP <= 65535)
                {
                    targetPort = parsedP;
                }
                string newTp;
                string certMsg;
                bool okCert = SelfInstaller.GenerateAndBindSelfSignedHttpsCert(targetPort, _state.HttpsCertThumbprint, out newTp, out certMsg);
                if (okCert)
                {
                    lock (_syncLock)
                    {
                        _state.HttpsCertThumbprint = newTp;
                        _state.UseHttps = true;
                        _state.Port = targetPort;
                        SaveState();
                    }
                    if (_chkUseHttps != null) _chkUseHttps.Checked = true;
                    RestartServerCleanly();
                    AppendLog(certMsg);
                    MessageBox.Show(this, certMsg + "\nThumbprint: " + newTp, "LootStream HTTPS", MessageBoxButtons.OK, MessageBoxIcon.Information);
                }
                else
                {
                    AppendLog(certMsg);
                    MessageBox.Show(this, certMsg, "LootStream HTTPS", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                }
                RefreshSettingsUi();
            };

            CyberPillButton btnApplyHttpsRestart = CreatePillButton("Save HTTPS & Restart Server", _green, _bg, 214, 34, 17, _cyan);
            btnApplyHttpsRestart.GradientStartColor = _green;
            btnApplyHttpsRestart.GradientEndColor = _cyan;
            btnApplyHttpsRestart.Location = new Point(260, 68);
            btnApplyHttpsRestart.Click += delegate
            {
                SaveSettingsAndRestartServer(true);
            };

            httpsCard.Controls.Add(_lblHttpsStatus);
            httpsCard.Controls.Add(_chkUseHttps);
            httpsCard.Controls.Add(btnGenHttpsCert);
            httpsCard.Controls.Add(btnApplyHttpsRestart);

            // Card 2: Server, Port, PIN, Discovery & Remote Access (Tailscale)
            RoundedPanel cfgCard = new RoundedPanel();
            cfgCard.Location = new Point(18, 178);
            cfgCard.Size = new Size(918, 216);
            cfgCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            cfgCard.BackColor = _surface;
            cfgCard.CornerRadius = 14;
            cfgCard.BorderColor = _border;

            Label lblName = MakeLabel("Host Display Name", 18, 14, _textSecondary);
            lblName.BackColor = Color.Transparent;
            _txtServerName = MakeTextBox(_state.ServerName, 18, 36, 230, _surfaceAlt, _textPrimary);

            Label lblPort = MakeLabel("Port", 264, 14, _textSecondary);
            lblPort.BackColor = Color.Transparent;
            _txtPort = MakeTextBox(_state.Port.ToString(), 264, 36, 78, _surfaceAlt, _textPrimary);

            string pinLabel = string.IsNullOrEmpty(_state.Pin) ? "Pairing PIN (optional)" : "New PIN (blank keeps)";
            Label lblPin = MakeLabel(pinLabel, 358, 14, _textSecondary);
            lblPin.BackColor = Color.Transparent;
            _txtPin = MakeTextBox("", 358, 36, 140, _surfaceAlt, _textPrimary);
            _txtPin.UseSystemPasswordChar = true;

            CyberPillButton btnSaveCfg = CreatePillButton("Save Server", _purple, Color.White, 114, 34, 17, Color.Transparent);
            btnSaveCfg.GradientStartColor = _purple;
            btnSaveCfg.GradientEndColor = _indigo;
            btnSaveCfg.Location = new Point(512, 32);
            btnSaveCfg.Click += delegate { SaveSettingsAndRestartServer(false); };

            CyberPillButton btnClearPin = CreatePillButton("Clear PIN", _surfaceAlt, _textSecondary, 92, 34, 17, _border);
            btnClearPin.Location = new Point(634, 32);
            btnClearPin.Click += delegate
            {
                lock (_syncLock)
                {
                    _state.Pin = "";
                    SaveState();
                }
                if (_txtPin != null) _txtPin.Text = "";
                AppendLog("Cleared pairing PIN.");
                RefreshSettingsUi();
            };

            _lblServerStatusPill = new Label();
            _lblServerStatusPill.Text = _isRunning ? "ONLINE" : "STOPPED";
            _lblServerStatusPill.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
            _lblServerStatusPill.ForeColor = _isRunning ? _green : _textSecondary;
            _lblServerStatusPill.BackColor = _surfaceAlt;
            _lblServerStatusPill.TextAlign = ContentAlignment.MiddleCenter;
            _lblServerStatusPill.Location = new Point(734, 33);
            _lblServerStatusPill.Size = new Size(74, 32);
            _lblServerStatusPill.Anchor = AnchorStyles.Top | AnchorStyles.Right;

            _btnToggleServer = CreatePillButton(_isRunning ? "Stop" : "Start", _isRunning ? Color.FromArgb(220, 38, 38) : _cyan, _isRunning ? Color.White : _bg, 86, 34, 17, Color.Transparent);
            _btnToggleServer.Location = new Point(816, 32);
            _btnToggleServer.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _btnToggleServer.Click += delegate { ToggleServer(); };

            _chkUdpDiscovery = new CheckBox();
            _chkUdpDiscovery.Text = "Enable UDP LAN auto-discovery beacon (port 8766)";
            _chkUdpDiscovery.Checked = (!_state.UdpDiscoveryEnabled.HasValue || _state.UdpDiscoveryEnabled.Value);
            _chkUdpDiscovery.ForeColor = _textPrimary;
            _chkUdpDiscovery.BackColor = Color.Transparent;
            _chkUdpDiscovery.Location = new Point(18, 86);
            _chkUdpDiscovery.Size = new Size(370, 24);
            _chkUdpDiscovery.CheckedChanged += delegate
            {
                lock (_syncLock)
                {
                    _state.UdpDiscoveryEnabled = _chkUdpDiscovery.Checked;
                    SaveState();
                }
            };

            CyberPillButton btnFirewall = CreatePillButton("Configure Windows Firewall && URLACL", _surfaceAlt, _sky, 254, 32, 16, _border);
            btnFirewall.Location = new Point(402, 82);
            btnFirewall.Click += delegate
            {
                int targetPort = _state.Port;
                int pParsed;
                if (_txtPort != null && int.TryParse(_txtPort.Text.Trim(), out pParsed) && pParsed >= 1024 && pParsed <= 65535)
                {
                    targetPort = pParsed;
                }
                SelfInstaller.TryAddFirewallRule(targetPort);
                AppendLog("Requested Windows Firewall & URLACL configuration for TCP " + targetPort + " / UDP 8766.");
            };

            _chkRemoteAccessTailscale = new CheckBox();
            _chkRemoteAccessTailscale.Text = "Remote Access (Tailscale) — detect 100.x.y.z IP & include in QR login";
            _chkRemoteAccessTailscale.Checked = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
            _chkRemoteAccessTailscale.ForeColor = _cyan;
            _chkRemoteAccessTailscale.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            _chkRemoteAccessTailscale.BackColor = Color.Transparent;
            _chkRemoteAccessTailscale.Location = new Point(18, 126);
            _chkRemoteAccessTailscale.Size = new Size(490, 24);
            _chkRemoteAccessTailscale.CheckedChanged += delegate
            {
                bool enabled = _chkRemoteAccessTailscale.Checked;
                lock (_syncLock)
                {
                    _state.RemoteAccessTailscaleEnabled = enabled;
                    SaveState();
                }
                if (enabled)
                {
                    RefreshTailscaleStatusAsync(true, true);
                }
                else
                {
                    lock (_syncLock)
                    {
                        _tailscaleStatusMessage = "Remote access off";
                    }
                    UpdateQrAndAddressLabels();
                    RefreshSettingsUi();
                }
            };

            CyberPillButton btnTailscaleRefresh = CreatePillButton("Check / Sign In Tailscale", _surfaceAlt, _green, 186, 30, 15, _border);
            btnTailscaleRefresh.Location = new Point(518, 122);
            btnTailscaleRefresh.Click += delegate
            {
                lock (_syncLock)
                {
                    _state.RemoteAccessTailscaleEnabled = true;
                    SaveState();
                }
                if (_chkRemoteAccessTailscale != null) _chkRemoteAccessTailscale.Checked = true;
                RefreshTailscaleStatusAsync(true, true);
            };

            _lnkTailscaleDownload = new LinkLabel();
            _lnkTailscaleDownload.Text = "Download Tailscale for Windows";
            _lnkTailscaleDownload.LinkColor = _sky;
            _lnkTailscaleDownload.ActiveLinkColor = _cyan;
            _lnkTailscaleDownload.BackColor = Color.Transparent;
            _lnkTailscaleDownload.Location = new Point(714, 127);
            _lnkTailscaleDownload.AutoSize = true;
            _lnkTailscaleDownload.LinkClicked += delegate
            {
                try { Process.Start("https://tailscale.com/download/windows"); } catch { }
            };

            _lblTailscaleStatus = new Label();
            _lblTailscaleStatus.Text = "LAN: " + GetLanUrl() + "  |  Tailscale: Off";
            _lblTailscaleStatus.Font = new Font("Consolas", 9.2f, FontStyle.Bold);
            _lblTailscaleStatus.ForeColor = _textSecondary;
            _lblTailscaleStatus.BackColor = Color.Transparent;
            _lblTailscaleStatus.Location = new Point(18, 162);
            _lblTailscaleStatus.Size = new Size(880, 38);
            _lblTailscaleStatus.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            cfgCard.Controls.Add(lblName);
            cfgCard.Controls.Add(_txtServerName);
            cfgCard.Controls.Add(lblPort);
            cfgCard.Controls.Add(_txtPort);
            cfgCard.Controls.Add(lblPin);
            cfgCard.Controls.Add(_txtPin);
            cfgCard.Controls.Add(btnSaveCfg);
            cfgCard.Controls.Add(btnClearPin);
            cfgCard.Controls.Add(_lblServerStatusPill);
            cfgCard.Controls.Add(_btnToggleServer);
            cfgCard.Controls.Add(_chkUdpDiscovery);
            cfgCard.Controls.Add(btnFirewall);
            cfgCard.Controls.Add(_chkRemoteAccessTailscale);
            cfgCard.Controls.Add(btnTailscaleRefresh);
            cfgCard.Controls.Add(_lnkTailscaleDownload);
            cfgCard.Controls.Add(_lblTailscaleStatus);

            // Card 3: Playback & Windows Startup Behavior
            RoundedPanel playbackCard = new RoundedPanel();
            playbackCard.Location = new Point(18, 406);
            playbackCard.Size = new Size(918, 126);
            playbackCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            playbackCard.BackColor = _surface;
            playbackCard.CornerRadius = 14;
            playbackCard.BorderColor = _border;

            Label lblPbHdr = MakeLabel("Video Decoder Fallback, Website Player && Startup", 18, 12, _gold);
            lblPbHdr.Font = new Font("Segoe UI", 10f, FontStyle.Bold);
            lblPbHdr.BackColor = Color.Transparent;

            _chkAutoWebFallback = new CheckBox();
            _chkAutoWebFallback.Text = "Automatically launch Website Player if Windows built-in decoder fails to display video";
            _chkAutoWebFallback.Checked = (!_state.AutoWebFallbackOnDecodeFail.HasValue || _state.AutoWebFallbackOnDecodeFail.Value);
            _chkAutoWebFallback.ForeColor = _textPrimary;
            _chkAutoWebFallback.BackColor = Color.Transparent;
            _chkAutoWebFallback.Location = new Point(18, 40);
            _chkAutoWebFallback.Size = new Size(860, 24);
            _chkAutoWebFallback.CheckedChanged += delegate
            {
                lock (_syncLock)
                {
                    _state.AutoWebFallbackOnDecodeFail = _chkAutoWebFallback.Checked;
                    SaveState();
                }
            };

            _chkPreferWebPlayer = new CheckBox();
            _chkPreferWebPlayer.Text = "Always open videos directly in LootStream Website Player instead of native Theater";
            _chkPreferWebPlayer.Checked = (_state.PreferWebTheaterPlayer.HasValue && _state.PreferWebTheaterPlayer.Value);
            _chkPreferWebPlayer.ForeColor = _textPrimary;
            _chkPreferWebPlayer.BackColor = Color.Transparent;
            _chkPreferWebPlayer.Location = new Point(18, 66);
            _chkPreferWebPlayer.Size = new Size(860, 24);
            _chkPreferWebPlayer.CheckedChanged += delegate
            {
                lock (_syncLock)
                {
                    _state.PreferWebTheaterPlayer = _chkPreferWebPlayer.Checked;
                    SaveState();
                }
            };

            _chkLaunchOnStartup = new CheckBox();
            _chkLaunchOnStartup.Text = "Launch LootStream Host automatically when Windows starts";
            _chkLaunchOnStartup.Checked = SelfInstaller.IsLaunchOnStartupEnabled();
            _chkLaunchOnStartup.ForeColor = _textPrimary;
            _chkLaunchOnStartup.BackColor = Color.Transparent;
            _chkLaunchOnStartup.Location = new Point(18, 92);
            _chkLaunchOnStartup.Size = new Size(640, 24);
            _chkLaunchOnStartup.CheckedChanged += delegate
            {
                SelfInstaller.SetLaunchOnStartup(_chkLaunchOnStartup.Checked, Application.ExecutablePath);
                AppendLog((_chkLaunchOnStartup.Checked ? "Enabled" : "Disabled") + " Windows auto-start.");
            };

            playbackCard.Controls.Add(lblPbHdr);
            playbackCard.Controls.Add(_chkAutoWebFallback);
            playbackCard.Controls.Add(_chkPreferWebPlayer);
            playbackCard.Controls.Add(_chkLaunchOnStartup);

            // Card 4: Private Movie & TV Metadata Keys
            RoundedPanel metaKeysCard = new RoundedPanel();
            metaKeysCard.Location = new Point(18, 544);
            metaKeysCard.Size = new Size(918, 102);
            metaKeysCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            metaKeysCard.BackColor = _surface;
            metaKeysCard.CornerRadius = 14;
            metaKeysCard.BorderColor = _border;

            _lblMetaKeyStatus = new Label();
            _lblMetaKeyStatus.Location = new Point(18, 12);
            _lblMetaKeyStatus.Size = new Size(640, 22);
            _lblMetaKeyStatus.Font = new Font("Segoe UI", 9.8f, FontStyle.Bold);
            _lblMetaKeyStatus.ForeColor = _purple;
            _lblMetaKeyStatus.BackColor = Color.Transparent;

            Label lblTmdb = MakeLabel("TMDb Key (private)", 18, 42, _textSecondary);
            lblTmdb.BackColor = Color.Transparent;
            _txtTmdbKey = MakeTextBox("", 18, 62, 236, _surfaceAlt, _textPrimary);
            _txtTmdbKey.UseSystemPasswordChar = true;

            Label lblOmdb = MakeLabel("OMDb Key (private)", 270, 42, _textSecondary);
            lblOmdb.BackColor = Color.Transparent;
            _txtOmdbKey = MakeTextBox("", 270, 62, 210, _surfaceAlt, _textPrimary);
            _txtOmdbKey.UseSystemPasswordChar = true;

            Button btnSaveKeys = CreatePillButton("Save Keys Privately", _green, _bg, 148, 32, 16, _cyan);
            btnSaveKeys.Location = new Point(498, 56);
            btnSaveKeys.Click += delegate
            {
                string tk = (_txtTmdbKey.Text ?? "").Trim();
                string ok = (_txtOmdbKey.Text ?? "").Trim();
                bool tmdbSet, omdbSet;
                SavePrivateMetadataKeys(tk, ok, !string.IsNullOrEmpty(tk), !string.IsNullOrEmpty(ok), out tmdbSet, out omdbSet);
                _txtTmdbKey.Text = "";
                _txtOmdbKey.Text = "";
                UpdateMetaKeyStatusLabel();
                if (tmdbSet || omdbSet) TriggerBackgroundEnrichment(false);
                AppendLog("Saved private metadata API keys into owner-only secrets.env.");
            };

            Button btnClearKeys = CreatePillButton("Clear Keys", _surfaceAlt, _coral, 104, 32, 16, _border);
            btnClearKeys.Location = new Point(656, 56);
            btnClearKeys.Click += delegate
            {
                bool tmdbSet, omdbSet;
                SavePrivateMetadataKeys("", "", true, true, out tmdbSet, out omdbSet);
                _txtTmdbKey.Text = "";
                _txtOmdbKey.Text = "";
                UpdateMetaKeyStatusLabel();
                AppendLog("Cleared stored metadata API keys.");
            };

            CyberPillButton btnMatchAll = CreatePillButton("Auto-Match Library", _surfaceAlt, _cyan, 140, 32, 16, _border);
            btnMatchAll.Location = new Point(768, 56);
            btnMatchAll.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnMatchAll.Click += delegate { TriggerBackgroundEnrichment(false); };

            metaKeysCard.Controls.Add(_lblMetaKeyStatus);
            metaKeysCard.Controls.Add(lblTmdb);
            metaKeysCard.Controls.Add(_txtTmdbKey);
            metaKeysCard.Controls.Add(lblOmdb);
            metaKeysCard.Controls.Add(_txtOmdbKey);
            metaKeysCard.Controls.Add(btnSaveKeys);
            metaKeysCard.Controls.Add(btnClearKeys);
            metaKeysCard.Controls.Add(btnMatchAll);
            UpdateMetaKeyStatusLabel();

            // Card 5: GitHub Releases Auto-Updater
            RoundedPanel updatesCard = new RoundedPanel();
            updatesCard.Location = new Point(18, 658);
            updatesCard.Size = new Size(918, 102);
            updatesCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            updatesCard.BackColor = _surface;
            updatesCard.CornerRadius = 14;
            updatesCard.BorderColor = _border;

            _lblUpdateCardStatus = new Label();
            _lblUpdateCardStatus.Location = new Point(18, 14);
            _lblUpdateCardStatus.Size = new Size(530, 22);
            _lblUpdateCardStatus.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            _lblUpdateCardStatus.Font = new Font("Segoe UI", 9.8f, FontStyle.Bold);
            _lblUpdateCardStatus.ForeColor = _green;
            _lblUpdateCardStatus.BackColor = Color.Transparent;

            _chkAutoCheckUpdates = new CheckBox();
            _chkAutoCheckUpdates.Text = "Automatically check GitHub Releases on launch";
            _chkAutoCheckUpdates.Checked = (!_state.AutoCheckUpdates.HasValue || _state.AutoCheckUpdates.Value);
            _chkAutoCheckUpdates.ForeColor = _textPrimary;
            _chkAutoCheckUpdates.BackColor = Color.Transparent;
            _chkAutoCheckUpdates.Location = new Point(560, 13);
            _chkAutoCheckUpdates.Size = new Size(340, 24);
            _chkAutoCheckUpdates.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            _chkAutoCheckUpdates.CheckedChanged += delegate
            {
                lock (_syncLock)
                {
                    _state.AutoCheckUpdates = _chkAutoCheckUpdates.Checked;
                    SaveState();
                }
            };

            CyberPillButton btnCheckUpdatesNow = CreatePillButton("Check GitHub Releases", _cyan, _bg, 178, 34, 17, _cyan);
            btnCheckUpdatesNow.GradientStartColor = _cyan;
            btnCheckUpdatesNow.GradientEndColor = _sky;
            btnCheckUpdatesNow.Location = new Point(18, 52);
            btnCheckUpdatesNow.Click += delegate { TriggerBackgroundUpdateCheck(true, 0); };

            _btnInstallUpdateCard = CreatePillButton("Download & Install Latest", _tintGreen, _green, 214, 34, 17, _green);
            _btnInstallUpdateCard.Location = new Point(206, 52);
            _btnInstallUpdateCard.Visible = true;
            _btnInstallUpdateCard.Click += delegate { InstallGitHubUpdateAsync(); };

            CyberPillButton btnViewReleasesCard = CreatePillButton("View Releases", _surfaceAlt, _textPrimary, 128, 34, 17, _border);
            btnViewReleasesCard.Location = new Point(430, 52);
            btnViewReleasesCard.Click += delegate { OpenGitHubReleasePage(); };

            updatesCard.Controls.Add(_lblUpdateCardStatus);
            updatesCard.Controls.Add(_chkAutoCheckUpdates);
            updatesCard.Controls.Add(btnCheckUpdatesNow);
            updatesCard.Controls.Add(_btnInstallUpdateCard);
            updatesCard.Controls.Add(btnViewReleasesCard);

            // Card 6: RetroArch Libretro Core Loader (Desktop & Web Arcade)
            RoundedPanel retroCard = new RoundedPanel();
            retroCard.Location = new Point(18, 772);
            retroCard.Size = new Size(918, 134);
            retroCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            retroCard.BackColor = _surface;
            retroCard.CornerRadius = 14;
            retroCard.BorderColor = _border;

            _lblRetroArchStatus = new Label();
            _lblRetroArchStatus.Text = "RetroArch Libretro Core Loader: Checking desktop cores...";
            _lblRetroArchStatus.Font = new Font("Segoe UI", 9.8f, FontStyle.Bold);
            _lblRetroArchStatus.ForeColor = _gold;
            _lblRetroArchStatus.BackColor = Color.Transparent;
            _lblRetroArchStatus.Location = new Point(18, 12);
            _lblRetroArchStatus.Size = new Size(880, 22);
            _lblRetroArchStatus.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            _chkPreferNativeRetroArch = new CheckBox();
            _chkPreferNativeRetroArch.Text = "Launch .nes/.sfc/.smc/.zip games in Desktop Native RetroArch when installed (otherwise Web Libretro)";
            _chkPreferNativeRetroArch.Checked = (_state.PreferNativeRetroArch.HasValue && _state.PreferNativeRetroArch.Value);
            _chkPreferNativeRetroArch.ForeColor = _textPrimary;
            _chkPreferNativeRetroArch.BackColor = Color.Transparent;
            _chkPreferNativeRetroArch.Location = new Point(18, 38);
            _chkPreferNativeRetroArch.Size = new Size(860, 24);
            _chkPreferNativeRetroArch.CheckedChanged += delegate
            {
                lock (_syncLock)
                {
                    _state.PreferNativeRetroArch = _chkPreferNativeRetroArch.Checked;
                    SaveState();
                }
            };

            Label lblRaExe = MakeLabel("retroarch.exe Path (optional)", 18, 68, _textSecondary);
            lblRaExe.BackColor = Color.Transparent;
            _txtRetroArchPath = MakeTextBox(_state.RetroArchPath ?? "", 18, 88, 300, _surfaceAlt, _textPrimary);

            Label lblRaCores = MakeLabel("Cores Directory (optional)", 334, 68, _textSecondary);
            lblRaCores.BackColor = Color.Transparent;
            _txtRetroArchCoresDir = MakeTextBox(_state.RetroArchCoresDir ?? "", 334, 88, 280, _surfaceAlt, _textPrimary);

            CyberPillButton btnSaveRetroArch = CreatePillButton("Save && Scan Cores", _gold, _bg, 160, 32, 16, Color.Transparent);
            btnSaveRetroArch.Location = new Point(628, 84);
            btnSaveRetroArch.Click += delegate
            {
                lock (_syncLock)
                {
                    _state.RetroArchPath = _txtRetroArchPath != null ? _txtRetroArchPath.Text.Trim() : "";
                    _state.RetroArchCoresDir = _txtRetroArchCoresDir != null ? _txtRetroArchCoresDir.Text.Trim() : "";
                    if (_chkPreferNativeRetroArch != null) _state.PreferNativeRetroArch = _chkPreferNativeRetroArch.Checked;
                    SaveState();
                }
                RefreshSettingsUi();
                AppendLog("Updated RetroArch Core Loader settings.");
            };

            retroCard.Controls.Add(_lblRetroArchStatus);
            retroCard.Controls.Add(_chkPreferNativeRetroArch);
            retroCard.Controls.Add(lblRaExe);
            retroCard.Controls.Add(_txtRetroArchPath);
            retroCard.Controls.Add(lblRaCores);
            retroCard.Controls.Add(_txtRetroArchCoresDir);
            retroCard.Controls.Add(btnSaveRetroArch);

            // Card 7: Host Profiles & Content Rating Limits (G, PG, PG-13, R, NC-17)
            RoundedPanel profilesCard = new RoundedPanel();
            profilesCard.Location = new Point(18, 918);
            profilesCard.Size = new Size(918, 124);
            profilesCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            profilesCard.BackColor = _surface;
            profilesCard.CornerRadius = 14;
            profilesCard.BorderColor = _border;

            _lblSettingsActiveProfile = new Label();
            _lblSettingsActiveProfile.Text = "Active Host Profile: Main  |  Current Rating Limit: NC-17 (syncs to Android)";
            _lblSettingsActiveProfile.Font = new Font("Segoe UI", 9.8f, FontStyle.Bold);
            _lblSettingsActiveProfile.ForeColor = _cyan;
            _lblSettingsActiveProfile.BackColor = Color.Transparent;
            _lblSettingsActiveProfile.Location = new Point(18, 12);
            _lblSettingsActiveProfile.Size = new Size(880, 22);
            _lblSettingsActiveProfile.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;

            Label lblRateHint = MakeLabel("Set the active profile max rating limit (automatically synced down to paired Android phones):", 18, 38, _textSecondary);
            lblRateHint.BackColor = Color.Transparent;
            lblRateHint.Size = new Size(880, 20);

            _settingsRatingBtns.Clear();
            int rx = 18;
            foreach (string rCode in ContentRatingLimits)
            {
                string capturedCode = rCode;
                CyberPillButton btnRate = CreatePillButton(capturedCode, _surfaceAlt, _textPrimary, 78, 34, 17, _border);
                btnRate.Tag = capturedCode;
                btnRate.Location = new Point(rx, 68);
                btnRate.Click += delegate
                {
                    HostProfileInfo curP = GetActiveProfile();
                    bool okU;
                    Dictionary<string, object> rU;
                    UpdateProfile(curP.id, null, capturedCode, null, true, out okU, out rU);
                };
                _settingsRatingBtns.Add(btnRate);
                profilesCard.Controls.Add(btnRate);
                rx += 88;
            }

            CyberPillButton btnLimitPg13Set = CreatePillButton("Limit to PG-13", _tintGreen, _green, 134, 34, 17, _green);
            btnLimitPg13Set.Location = new Point(rx + 8, 68);
            btnLimitPg13Set.Click += delegate
            {
                HostProfileInfo curP = GetActiveProfile();
                bool okU;
                Dictionary<string, object> rU;
                UpdateProfile(curP.id, null, "PG-13", null, true, out okU, out rU);
            };

            CyberPillButton btnManageProfilesSet = CreatePillButton("Switch / Add Profiles...", _purple, Color.White, 178, 34, 17, Color.Transparent);
            btnManageProfilesSet.Location = new Point(rx + 152, 68);
            btnManageProfilesSet.Click += delegate { ShowProfilesDialog(false); };

            profilesCard.Controls.Add(_lblSettingsActiveProfile);
            profilesCard.Controls.Add(lblRateHint);
            profilesCard.Controls.Add(btnLimitPg13Set);
            profilesCard.Controls.Add(btnManageProfilesSet);

            _settingsPage.Controls.Add(lblHdr);
            _settingsPage.Controls.Add(httpsCard);
            _settingsPage.Controls.Add(cfgCard);
            _settingsPage.Controls.Add(playbackCard);
            _settingsPage.Controls.Add(metaKeysCard);
            _settingsPage.Controls.Add(updatesCard);
            _settingsPage.Controls.Add(retroCard);
            _settingsPage.Controls.Add(profilesCard);

            RefreshUpdateUi();
            RefreshSettingsUi();
            RefreshProfileUi();
        }

        private void RefreshSettingsUi()
        {
            RunOnUi(delegate
            {
                if (_lblHttpsStatus != null)
                {
                    string tp = !string.IsNullOrEmpty(_state.HttpsCertThumbprint) ? (" | Cert: " + _state.HttpsCertThumbprint.Substring(0, Math.Min(12, _state.HttpsCertThumbprint.Length)) + "...") : "";
                    if (_httpsActive)
                    {
                        _lblHttpsStatus.Text = "HTTPS / TLS Security: HTTPS ACTIVE (" + GetLanUrl() + ")" + tp;
                        _lblHttpsStatus.ForeColor = _green;
                    }
                    else if (_state.UseHttps)
                    {
                        _lblHttpsStatus.Text = "HTTPS / TLS Security: Enabled (restart server or generate cert if HTTP fallback active)" + tp;
                        _lblHttpsStatus.ForeColor = _gold;
                    }
                    else
                    {
                        _lblHttpsStatus.Text = "HTTPS / TLS Security: HTTP Mode (click Generate Self-Signed Cert for encrypted HTTPS)";
                        _lblHttpsStatus.ForeColor = _cyan;
                    }
                }
                if (_chkUseHttps != null) _chkUseHttps.Checked = _state.UseHttps;
                if (_chkUdpDiscovery != null) _chkUdpDiscovery.Checked = (!_state.UdpDiscoveryEnabled.HasValue || _state.UdpDiscoveryEnabled.Value);
                if (_chkAutoWebFallback != null) _chkAutoWebFallback.Checked = (!_state.AutoWebFallbackOnDecodeFail.HasValue || _state.AutoWebFallbackOnDecodeFail.Value);
                if (_chkPreferWebPlayer != null) _chkPreferWebPlayer.Checked = (_state.PreferWebTheaterPlayer.HasValue && _state.PreferWebTheaterPlayer.Value);
                if (_txtServerName != null && !string.IsNullOrEmpty(_state.ServerName)) _txtServerName.Text = _state.ServerName;
                if (_txtPort != null) _txtPort.Text = _state.Port.ToString();
                if (_chkPreferNativeRetroArch != null) _chkPreferNativeRetroArch.Checked = (_state.PreferNativeRetroArch.HasValue && _state.PreferNativeRetroArch.Value);
                if (_txtRetroArchPath != null) _txtRetroArchPath.Text = _state.RetroArchPath ?? "";
                if (_txtRetroArchCoresDir != null) _txtRetroArchCoresDir.Text = _state.RetroArchCoresDir ?? "";
                if (_chkRemoteAccessTailscale != null)
                {
                    bool tsOn = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
                    if (_chkRemoteAccessTailscale.Checked != tsOn) _chkRemoteAccessTailscale.Checked = tsOn;
                }
                if (_lblTailscaleStatus != null)
                {
                    bool tsEnabled = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
                    string lanUrl = GetLanUrl();
                    if (!tsEnabled)
                    {
                        _lblTailscaleStatus.Text = "LAN: " + lanUrl + "  |  Tailscale: Off";
                        _lblTailscaleStatus.ForeColor = _textSecondary;
                    }
                    else if (!string.IsNullOrEmpty(_tailscaleIpv4))
                    {
                        _lblTailscaleStatus.Text = "LAN: " + lanUrl + "  |  Tailscale: " + _tailscaleIpv4 + " (" + GetTailscaleUrl() + ")";
                        _lblTailscaleStatus.ForeColor = _green;
                    }
                    else
                    {
                        _lblTailscaleStatus.Text = "LAN: " + lanUrl + "  |  " + (_tailscaleStatusMessage ?? "Checking Tailscale...");
                        _lblTailscaleStatus.ForeColor = _gold;
                    }
                }
                if (_lblRetroArchStatus != null)
                {
                    Dictionary<string, object> raInfo = DiscoverRetroArchSetup();
                    bool raInstalled = raInfo.ContainsKey("installed") && Convert.ToBoolean(raInfo["installed"]);
                    List<Dictionary<string, object>> raCores = raInfo["cores"] as List<Dictionary<string, object>>;
                    int coreCnt = raCores != null ? raCores.Count : 0;
                    _lblRetroArchStatus.Text = raInstalled
                        ? string.Format("RetroArch Libretro Core Loader: Desktop RetroArch Ready ({0} NES/SNES cores) + Web Libretro Ready", coreCnt)
                        : "RetroArch Libretro Core Loader: Web Libretro Active (Nestopia / FCEUmm / Snes9x) - Optional Desktop RetroArch not detected";
                    _lblRetroArchStatus.ForeColor = raInstalled ? _green : _gold;
                }
            });
        }

        private void SaveSettingsAndRestartServer(bool restartEvenIfSamePort)
        {
            int parsedPort = _state.Port;
            if (_txtPort != null && int.TryParse(_txtPort.Text.Trim(), out parsedPort) && parsedPort >= 1024 && parsedPort <= 65535)
            {
                // valid
            }
            else
            {
                parsedPort = _state.Port;
                if (_txtPort != null) _txtPort.Text = parsedPort.ToString();
            }

            bool wantHttps = _chkUseHttps != null ? _chkUseHttps.Checked : _state.UseHttps;
            bool needRestart = restartEvenIfSamePort || (parsedPort != _state.Port) || (wantHttps != _httpsActive);

            lock (_syncLock)
            {
                if (_txtServerName != null && !string.IsNullOrEmpty(_txtServerName.Text.Trim()))
                {
                    _state.ServerName = _txtServerName.Text.Trim();
                }
                if (_txtPin != null)
                {
                    string typedPin = _txtPin.Text.Trim();
                    if (!string.IsNullOrEmpty(typedPin))
                    {
                        _state.Pin = typedPin;
                        _txtPin.Text = "";
                    }
                }
                _state.Port = parsedPort;
                _state.UseHttps = wantHttps;
                if (_chkUdpDiscovery != null) _state.UdpDiscoveryEnabled = _chkUdpDiscovery.Checked;
                if (_chkAutoWebFallback != null) _state.AutoWebFallbackOnDecodeFail = _chkAutoWebFallback.Checked;
                if (_chkPreferWebPlayer != null) _state.PreferWebTheaterPlayer = _chkPreferWebPlayer.Checked;
                if (_chkPreferNativeRetroArch != null) _state.PreferNativeRetroArch = _chkPreferNativeRetroArch.Checked;
                if (_txtRetroArchPath != null) _state.RetroArchPath = _txtRetroArchPath.Text.Trim();
                if (_txtRetroArchCoresDir != null) _state.RetroArchCoresDir = _txtRetroArchCoresDir.Text.Trim();
                SaveState();
            }

            if (wantHttps && string.IsNullOrEmpty(_state.HttpsCertThumbprint))
            {
                string newTp;
                string certMsg;
                bool okCert = SelfInstaller.GenerateAndBindSelfSignedHttpsCert(parsedPort, "", out newTp, out certMsg);
                if (okCert)
                {
                    lock (_syncLock)
                    {
                        _state.HttpsCertThumbprint = newTp;
                        SaveState();
                    }
                }
                AppendLog(certMsg);
            }

            if (needRestart)
            {
                RestartServerCleanly();
            }
            else
            {
                AppendLog("Saved host configuration.");
                RefreshSettingsUi();
            }
            RefreshSettingsUi();
        }

        private void RestartServerCleanly()
        {
            StopServer();
            StartServer();
            RefreshSettingsUi();
        }

        private void UpdateMetaKeyStatusLabel()
        {
            if (_lblMetaKeyStatus == null) return;
            bool tmdbSet, omdbSet;
            GetMetadataProviderStatus(out tmdbSet, out omdbSet);
            _lblMetaKeyStatus.Text = string.Format(
                "Metadata Providers: IMDb (Built-in Active)  |  TMDb: {0}  |  OMDb: {1}",
                tmdbSet ? "Configured" : "Optional",
                omdbSet ? "Configured" : "Optional"
            );
        }

        private void SwitchTab(AppTab tab)
        {
            _activeTab = tab;
            if (tab != AppTab.TvShows)
            {
                _selectedSeriesKey = null;
                _selectedSeasonNumber = null;
            }
            UpdateSidebarSelection();
            _libraryPage.Visible = (tab == AppTab.Home || tab == AppTab.Movies || tab == AppTab.TvShows || tab == AppTab.Games || tab == AppTab.Music);
            _theaterPage.Visible = (tab == AppTab.Theater);
            _foldersPage.Visible = (tab == AppTab.Folders);
            if (_settingsPage != null) _settingsPage.Visible = (tab == AppTab.Settings);
            UpdateMiniPlayerVisibility();
            if (_libraryPage.Visible) RenderActiveTab();
            if (tab == AppTab.Folders)
            {
                RefreshPairedDevicesList();
            }
            if (tab == AppTab.Settings)
            {
                UpdateMetaKeyStatusLabel();
                RefreshSettingsUi();
                RefreshUpdateUi();
            }
        }

        private void UpdateSidebarSelection()
        {
            Button[] all = new Button[] { _navHome, _navMovies, _navTv, _navGames, _navMusic, _navTheater, _navFolders, _navSettings };
            AppTab[] tabs = new AppTab[] { AppTab.Home, AppTab.Movies, AppTab.TvShows, AppTab.Games, AppTab.Music, AppTab.Theater, AppTab.Folders, AppTab.Settings };
            Color[] accents = new Color[] { _cyan, _sky, _purple, _gold, _green, _coral, _indigo, _cyan };

            for (int i = 0; i < all.Length; i++)
            {
                if (all[i] == null) continue;
                bool active = (_activeTab == tabs[i]);
                Color ac = accents[i];
                all[i].BackColor = active ? _surface : _sidebarBg;
                all[i].ForeColor = active ? ac : _textSecondary;
                CyberPillButton pb = all[i] as CyberPillButton;
                if (pb != null)
                {
                    pb.GradientStartColor = Color.Empty;
                    pb.GradientEndColor = Color.Empty;
                    pb.LeftIndicatorColor = active ? ac : Color.Transparent;
                    pb.PillBorderColor = active ? Color.FromArgb(34, 48, 77) : Color.Transparent;
                    pb.BorderThickness = 1.0f;
                    pb.Invalidate();
                }
            }
        }

        private void UpdateSidebarCounts()
        {
            int movies = 0;
            int tv = 0;
            int games = 0;
            int music = 0;
            HostProfileInfo activeProf = GetActiveProfile();
            string maxR = NormalizeProfileMaxRating(activeProf.maxRating, "NC-17");
            lock (_syncLock)
            {
                Dictionary<string, string> seriesRatingMap = BuildSeriesRatingMap(_catalog, _state.MetadataById);
                foreach (MediaEntry e in _catalog)
                {
                    MediaMetadataInfo m = (_state.MetadataById != null && _state.MetadataById.ContainsKey(e.Id))
                        ? _state.MetadataById[e.Id]
                        : null;
                    string itemRating = ResolveEffectiveContentRating(e, m, seriesRatingMap);
                    if (!IsRatingAllowedForProfile(itemRating, maxR)) continue;
                    string mt = (m != null && !string.IsNullOrEmpty(m.MediaType)) ? m.MediaType : e.MediaType;
                    if (mt == "AUDIO") music++;
                    else if (mt == "GAME") games++;
                    else if (mt == "EPISODE" || mt == "SERIES") tv++;
                    else movies++;
                }
            }
            if (_navMovies != null) _navMovies.Text = "Movies (" + movies + ")";
            if (_navTv != null) _navTv.Text = "TV Shows (" + tv + ")";
            if (_navGames != null) _navGames.Text = "Games (" + games + ")";
            if (_navMusic != null) _navMusic.Text = "Music (" + music + ")";
        }

        private void UpdateMiniPlayerVisibility()
        {
            if (_miniPlayerBar == null) return;
            _miniPlayerBar.Visible = (!_isFullscreen && _activeTab != AppTab.Theater && _currentItem != null);
        }

        private void DisposeCardBitmaps()
        {
            foreach (Image img in _cardBitmaps)
            {
                try { if (img != null) img.Dispose(); } catch { }
            }
            _cardBitmaps.Clear();
        }

        private void RenderActiveTab()
        {
            if (!_libraryPage.Visible) return;
            _mediaGrid.SuspendLayout();
            _mediaGrid.Controls.Clear();
            DisposeCardBitmaps();

            List<MediaEntry> snapshot;
            Dictionary<string, ItemProgress> progSnapshot;
            Dictionary<string, MediaMetadataInfo> metaSnapshot;
            HostProfileInfo activeProf = GetActiveProfile();
            string maxR = NormalizeProfileMaxRating(activeProf.maxRating, "NC-17");
            lock (_syncLock)
            {
                snapshot = new List<MediaEntry>();
                progSnapshot = new Dictionary<string, ItemProgress>(_state.Progress);
                metaSnapshot = new Dictionary<string, MediaMetadataInfo>(_state.MetadataById);
                Dictionary<string, string> seriesRatingMap = BuildSeriesRatingMap(_catalog, metaSnapshot);
                foreach (MediaEntry e in _catalog)
                {
                    MediaMetadataInfo m = metaSnapshot.ContainsKey(e.Id) ? metaSnapshot[e.Id] : null;
                    string itemRating = ResolveEffectiveContentRating(e, m, seriesRatingMap);
                    if (IsRatingAllowedForProfile(itemRating, maxR))
                    {
                        snapshot.Add(e);
                    }
                }
            }

            if (_activeTab == AppTab.Home)
            {
                _filterBar.Visible = false;
                _lblPageHeading.Text = "Home & Studio";
                _lblPageHeading.ForeColor = _textPrimary;
                _lblPageSubheading.Text = snapshot.Count + " indexed media items visible for " + activeProf.name + " (max " + maxR + ")";
                RenderHomeDashboard(snapshot, progSnapshot, metaSnapshot);
                _mediaGrid.ResumeLayout();
                return;
            }

            _filterBar.Visible = true;
            Color tabAccent = _activeTab == AppTab.Movies ? _sky
                : (_activeTab == AppTab.TvShows ? _purple
                : (_activeTab == AppTab.Games ? _gold
                : _green));
            _lblPageHeading.ForeColor = _textPrimary;

            StyleFilterButton(_btnFilterAll as CyberPillButton, _libraryFilter == "ALL", _cyan, Color.FromArgb(0, 216, 255), _green, _bg, _textPrimary);
            StyleFilterButton(_btnFilterFav as CyberPillButton, _libraryFilter == "FAV", _gold, Color.FromArgb(251, 191, 36), Color.FromArgb(245, 158, 11), _bg, _gold);
            StyleFilterButton(_btnFilterUnwatched as CyberPillButton, _libraryFilter == "UNWATCHED", _purple, Color.FromArgb(167, 139, 250), Color.FromArgb(129, 140, 248), Color.White, _purple);
            StyleFilterButton(_btnFilterNeedsMeta as CyberPillButton, _libraryFilter == "NEEDSMETA", _coral, Color.FromArgb(251, 113, 133), Color.FromArgb(244, 63, 94), Color.White, _coral);

            List<MediaEntry> filtered = new List<MediaEntry>();
            string q = (_searchQuery ?? "").ToLowerInvariant();
            foreach (MediaEntry e in snapshot)
            {
                MediaMetadataInfo meta = metaSnapshot.ContainsKey(e.Id) ? metaSnapshot[e.Id] : null;
                string effType = (meta != null && !string.IsNullOrEmpty(meta.MediaType)) ? meta.MediaType : e.MediaType;
                bool matchesTab = false;
                if (_activeTab == AppTab.Movies) matchesTab = (effType == "MOVIE" || effType == "VIDEO");
                else if (_activeTab == AppTab.TvShows) matchesTab = (effType == "EPISODE" || effType == "SERIES");
                else if (_activeTab == AppTab.Games) matchesTab = (effType == "GAME");
                else if (_activeTab == AppTab.Music) matchesTab = (effType == "AUDIO");
                if (!matchesTab) continue;

                ItemProgress prog = progSnapshot.ContainsKey(e.Id) ? progSnapshot[e.Id] : null;
                if (_libraryFilter == "FAV" && (prog == null || !prog.IsFavorite)) continue;
                if (_libraryFilter == "UNWATCHED" && prog != null && prog.WatchStatus == "WATCHED") continue;
                if (_libraryFilter == "NEEDSMETA")
                {
                    bool hasMeta = (meta != null && (!string.IsNullOrEmpty(meta.Overview) || !string.IsNullOrEmpty(meta.PosterUrl)));
                    if (hasMeta || effType == "AUDIO") continue;
                }

                if (!string.IsNullOrEmpty(q))
                {
                    string effTitle = (meta != null && !string.IsNullOrEmpty(meta.Title)) ? meta.Title : e.Title;
                    string effPlot = (meta != null && !string.IsNullOrEmpty(meta.Overview)) ? meta.Overview : "";
                    bool hit = (effTitle ?? "").ToLowerInvariant().Contains(q) ||
                               (e.Title ?? "").ToLowerInvariant().Contains(q) ||
                               (e.Subtitle ?? "").ToLowerInvariant().Contains(q) ||
                               (e.SeriesName ?? "").ToLowerInvariant().Contains(q) ||
                               effPlot.ToLowerInvariant().Contains(q);
                    if (!hit) continue;
                }
                filtered.Add(e);
            }

            if (_activeTab == AppTab.Movies) _lblPageHeading.Text = "Movies";
            else if (_activeTab == AppTab.TvShows) _lblPageHeading.Text = "TV Shows";
            else if (_activeTab == AppTab.Games) _lblPageHeading.Text = "Games";
            else _lblPageHeading.Text = "Music";
            _lblPageSubheading.Text = filtered.Count + " items matching";

            if (_activeTab == AppTab.TvShows && filtered.Count > 0)
            {
                RenderTvShowsHierarchy(filtered, progSnapshot, metaSnapshot);
                _mediaGrid.ResumeLayout();
                return;
            }

            if (filtered.Count == 0)
            {
                RoundedPanel emptyBox = new RoundedPanel();
                emptyBox.Size = new Size(Math.Max(620, _mediaGrid.ClientSize.Width - 48), 140);
                emptyBox.Margin = new Padding(6, 14, 6, 8);
                emptyBox.BackColor = _surface;
                emptyBox.CornerRadius = 18;
                emptyBox.BorderColor = _border;

                Panel emptyIcon = new DoubleBufferedPanel();
                emptyIcon.Size = new Size(46, 46);
                emptyIcon.Location = new Point(26, 46);
                emptyIcon.BackColor = _surface;
                string glyphKind = _activeTab == AppTab.Movies ? "movie" : (_activeTab == AppTab.TvShows ? "tv" : (_activeTab == AppTab.Games ? "game" : "music"));
                emptyIcon.Paint += delegate(object s, PaintEventArgs pe)
                {
                    CyberUiAssets.DrawVectorGlyph(pe.Graphics, glyphKind, new RectangleF(4f, 4f, 38f, 38f), tabAccent);
                };

                Label lblEmptyTitle = new Label();
                lblEmptyTitle.Text = "No matching items in this view";
                lblEmptyTitle.ForeColor = _textPrimary;
                lblEmptyTitle.BackColor = _surface;
                lblEmptyTitle.Font = new Font("Segoe UI", 12f, FontStyle.Bold);
                lblEmptyTitle.Location = new Point(88, 36);
                lblEmptyTitle.Size = new Size(420, 26);

                Label lblEmpty = new Label();
                lblEmpty.Text = "Add a media folder or clear the active filter/search to browse your collection.";
                lblEmpty.ForeColor = _textSecondary;
                lblEmpty.BackColor = _surface;
                lblEmpty.Font = new Font("Segoe UI", 9.5f);
                lblEmpty.Location = new Point(88, 66);
                lblEmpty.Size = new Size(460, 42);

                CyberPillButton btnEmptyAdd = CreatePillButton("+ Add Media Folder", _green, _bg, 156, 36, 18, _cyan);
                btnEmptyAdd.GradientStartColor = _green;
                btnEmptyAdd.GradientEndColor = _cyan;
                btnEmptyAdd.Location = new Point(emptyBox.Width - 182, 52);
                btnEmptyAdd.Anchor = AnchorStyles.Top | AnchorStyles.Right;
                btnEmptyAdd.Click += delegate { AddFolder(); RenderActiveTab(); };

                emptyBox.Controls.Add(emptyIcon);
                emptyBox.Controls.Add(lblEmptyTitle);
                emptyBox.Controls.Add(lblEmpty);
                emptyBox.Controls.Add(btnEmptyAdd);
                _mediaGrid.Controls.Add(emptyBox);
            }
            else
            {
                foreach (MediaEntry item in filtered)
                {
                    ItemProgress prog = progSnapshot.ContainsKey(item.Id) ? progSnapshot[item.Id] : null;
                    MediaMetadataInfo meta = metaSnapshot.ContainsKey(item.Id) ? metaSnapshot[item.Id] : null;
                    _mediaGrid.Controls.Add(CreateMediaCard(item, prog, meta, filtered));
                }
            }

            _mediaGrid.ResumeLayout();
        }

        private void StyleFilterButton(CyberPillButton btn, bool active, Color borderColor, Color gStart, Color gEnd, Color activeFg, Color idleFg)
        {
            if (btn == null) return;
            btn.BackColor = active ? gStart : _surface;
            btn.ForeColor = active ? activeFg : idleFg;
            btn.GradientStartColor = active ? gStart : Color.Empty;
            btn.GradientEndColor = active ? gEnd : Color.Empty;
            btn.PillBorderColor = active ? borderColor : _border;
            btn.BorderThickness = 1;
            btn.Invalidate();
        }

        private void RenderTvShowsHierarchy(
            List<MediaEntry> filtered,
            Dictionary<string, ItemProgress> progSnapshot,
            Dictionary<string, MediaMetadataInfo> metaSnapshot)
        {
            Dictionary<string, List<MediaEntry>> groupsByKey = new Dictionary<string, List<MediaEntry>>();
            Dictionary<string, string> displayNameByKey = new Dictionary<string, string>();
            List<string> orderedKeys = new List<string>();

            foreach (MediaEntry item in filtered)
            {
                string showName = !string.IsNullOrEmpty(item.SeriesName)
                    ? item.SeriesName.Trim()
                    : (!string.IsNullOrEmpty(item.Subtitle) ? item.Subtitle.Trim() : item.Title);
                if (string.IsNullOrEmpty(showName)) showName = "TV Series";
                string showKey = showName.ToLowerInvariant();
                if (!groupsByKey.ContainsKey(showKey))
                {
                    groupsByKey[showKey] = new List<MediaEntry>();
                    displayNameByKey[showKey] = showName;
                    orderedKeys.Add(showKey);
                }
                groupsByKey[showKey].Add(item);
            }
            orderedKeys.Sort(delegate(string a, string b)
            {
                return string.Compare(displayNameByKey[a], displayNameByKey[b], StringComparison.OrdinalIgnoreCase);
            });

            if (!string.IsNullOrEmpty(_selectedSeriesKey) && groupsByKey.ContainsKey(_selectedSeriesKey))
            {
                List<MediaEntry> showItems = new List<MediaEntry>(groupsByKey[_selectedSeriesKey]);
                string showTitle = displayNameByKey[_selectedSeriesKey];
                Dictionary<int, List<MediaEntry>> bySeason = new Dictionary<int, List<MediaEntry>>();
                string showPoster = "";
                string showBackdrop = "";
                string showLocalPoster = "";
                string showOverview = "";
                double? bestRating = null;

                foreach (MediaEntry ep in showItems)
                {
                    MediaMetadataInfo m = metaSnapshot.ContainsKey(ep.Id) ? metaSnapshot[ep.Id] : null;
                    if (string.IsNullOrEmpty(showLocalPoster) && !string.IsNullOrEmpty(ep.PosterPath)) showLocalPoster = ep.PosterPath;
                    if (m != null)
                    {
                        if (string.IsNullOrEmpty(showPoster))
                        {
                            if (!string.IsNullOrEmpty(m.SeriesPosterUrl)) showPoster = m.SeriesPosterUrl;
                            else if (!string.IsNullOrEmpty(m.PosterUrl)) showPoster = m.PosterUrl;
                        }
                        if (string.IsNullOrEmpty(showBackdrop) && !string.IsNullOrEmpty(m.BackdropUrl))
                        {
                            showBackdrop = m.BackdropUrl;
                        }
                        if (string.IsNullOrEmpty(showOverview))
                        {
                            if (!string.IsNullOrEmpty(m.SeriesOverview)) showOverview = m.SeriesOverview;
                            else if (!string.IsNullOrEmpty(m.Overview)) showOverview = m.Overview;
                        }
                        if (!bestRating.HasValue && m.CommunityRating.HasValue) bestRating = m.CommunityRating;
                    }
                    int sNum = ep.SeasonNumber.HasValue ? ep.SeasonNumber.Value : 1;
                    if (!bySeason.ContainsKey(sNum)) bySeason[sNum] = new List<MediaEntry>();
                    bySeason[sNum].Add(ep);
                }

                List<int> seasons = new List<int>(bySeason.Keys);
                seasons.Sort();
                int activeSeason = (_selectedSeasonNumber.HasValue && bySeason.ContainsKey(_selectedSeasonNumber.Value))
                    ? _selectedSeasonNumber.Value
                    : seasons[0];
                _selectedSeasonNumber = activeSeason;

                List<MediaEntry> seasonEps = new List<MediaEntry>(bySeason[activeSeason]);
                seasonEps.Sort(delegate(MediaEntry a, MediaEntry b)
                {
                    int ea = a.EpisodeNumber.HasValue ? a.EpisodeNumber.Value : 9999;
                    int eb = b.EpisodeNumber.HasValue ? b.EpisodeNumber.Value : 9999;
                    if (ea != eb) return ea.CompareTo(eb);
                    return string.Compare(a.Title ?? "", b.Title ?? "", StringComparison.OrdinalIgnoreCase);
                });

                _lblPageHeading.Text = showTitle;
                _lblPageSubheading.Text = seasons.Count + (seasons.Count == 1 ? " Season" : " Seasons") + "  |  Season " + activeSeason + " (" + seasonEps.Count + " episodes)";

                int stageWidth = Math.Max(680, _mediaGrid.ClientSize.Width - 40);
                RoundedPanel hero = new RoundedPanel();
                hero.Size = new Size(stageWidth, 212);
                hero.Margin = new Padding(6, 4, 6, 14);
                hero.BackColor = _surface;
                hero.CornerRadius = 18;
                hero.BorderColor = _border;
                hero.TopAccentHeight = 0;

                CyberPillButton btnBackShows = CreatePillButton("< All TV Shows", _surfaceAlt, _cyan, 134, 30, 15, _border);
                btnBackShows.Location = new Point(16, 14);
                btnBackShows.Click += delegate
                {
                    _selectedSeriesKey = null;
                    _selectedSeasonNumber = null;
                    RenderActiveTab();
                };
                hero.Controls.Add(btnBackShows);

                CinemaPosterCanvas heroPoster = new CinemaPosterCanvas();
                heroPoster.Size = new Size(106, 152);
                heroPoster.Location = new Point(16, 50);
                heroPoster.AccentColor = _purple;
                heroPoster.CategoryKind = "tv";
                heroPoster.FallbackSubLabel = "SERIES";
                if (bestRating.HasValue && bestRating.Value > 0)
                {
                    heroPoster.BadgeTopLeft = string.Format("{0:0.0}", bestRating.Value);
                }
                heroPoster.Click += delegate
                {
                    if (seasonEps.Count > 0) PlayMediaItem(seasonEps[0], seasonEps);
                };

                Image localHeroImg = CyberUiAssets.LoadImageUnlocked(showLocalPoster);
                if (localHeroImg != null)
                {
                    heroPoster.SetSourceImage(localHeroImg);
                    localHeroImg.Dispose();
                }
                else if (!string.IsNullOrEmpty(showPoster) && showPoster.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                {
                    Image cachedHero = TryGetOrFetchRemotePosterForCanvas(showPoster, heroPoster);
                    if (cachedHero != null) heroPoster.SetSourceImage(cachedHero);
                }
                hero.Controls.Add(heroPoster);

                Label lblHeroShow = new Label();
                lblHeroShow.Text = showTitle;
                lblHeroShow.Font = new Font("Segoe UI", 16f, FontStyle.Bold);
                lblHeroShow.ForeColor = _textPrimary;
                lblHeroShow.BackColor = Color.Transparent;
                lblHeroShow.Location = new Point(138, 48);
                lblHeroShow.Size = new Size(Math.Max(220, stageWidth - 330), 32);
                hero.Controls.Add(lblHeroShow);

                Label lblHeroMeta = new Label();
                lblHeroMeta.Text = seasons.Count + (seasons.Count == 1 ? " Season" : " Seasons") +
                    "  |  " + showItems.Count + " Episodes" +
                    (bestRating.HasValue ? ("  |  IMDb " + string.Format("{0:0.0}", bestRating.Value)) : "");
                lblHeroMeta.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
                lblHeroMeta.ForeColor = _purple;
                lblHeroMeta.BackColor = Color.Transparent;
                lblHeroMeta.Location = new Point(138, 82);
                lblHeroMeta.Size = new Size(Math.Max(220, stageWidth - 330), 20);
                hero.Controls.Add(lblHeroMeta);

                Label lblHeroDesc = new Label();
                lblHeroDesc.Text = !string.IsNullOrEmpty(showOverview)
                    ? showOverview
                    : "Select Season 1, Season 2, Season 3 below to browse episodes with IMDb artwork and resume tracking.";
                lblHeroDesc.Font = new Font("Segoe UI", 9f);
                lblHeroDesc.ForeColor = _textSecondary;
                lblHeroDesc.BackColor = Color.Transparent;
                lblHeroDesc.Location = new Point(138, 106);
                lblHeroDesc.Size = new Size(Math.Max(220, stageWidth - 330), 46);
                hero.Controls.Add(lblHeroDesc);

                CyberPillButton btnPlaySeason = CreatePillButton("Play Season " + activeSeason, _green, _bg, 152, 36, 18, _cyan);
                btnPlaySeason.LeftGlyph = "play";
                btnPlaySeason.GradientStartColor = _green;
                btnPlaySeason.GradientEndColor = _cyan;
                btnPlaySeason.Location = new Point(stageWidth - 170, 50);
                btnPlaySeason.Anchor = AnchorStyles.Top | AnchorStyles.Right;
                btnPlaySeason.Click += delegate
                {
                    if (seasonEps.Count > 0) PlayMediaItem(seasonEps[0], seasonEps);
                };
                hero.Controls.Add(btnPlaySeason);

                FlowLayoutPanel seasonBar = new FlowLayoutPanel();
                seasonBar.Location = new Point(136, 158);
                seasonBar.Size = new Size(Math.Max(220, stageWidth - 156), 44);
                seasonBar.BackColor = Color.Transparent;
                seasonBar.WrapContents = true;
                foreach (int sNum in seasons)
                {
                    int capturedSeason = sNum;
                    bool isSel = (sNum == activeSeason);
                    CyberPillButton sBtn = CreatePillButton(
                        "Season " + sNum + " (" + bySeason[sNum].Count + ")",
                        isSel ? _purple : _surfaceAlt,
                        isSel ? Color.White : _textSecondary,
                        126,
                        32,
                        16,
                        isSel ? _purple : _border
                    );
                    if (isSel)
                    {
                        sBtn.GradientStartColor = _purple;
                        sBtn.GradientEndColor = _indigo;
                    }
                    sBtn.Margin = new Padding(0, 0, 8, 4);
                    sBtn.Click += delegate
                    {
                        _selectedSeasonNumber = capturedSeason;
                        RenderActiveTab();
                    };
                    seasonBar.Controls.Add(sBtn);
                }
                hero.Controls.Add(seasonBar);
                _mediaGrid.Controls.Add(hero);

                foreach (MediaEntry ep in seasonEps)
                {
                    ItemProgress prog = progSnapshot.ContainsKey(ep.Id) ? progSnapshot[ep.Id] : null;
                    MediaMetadataInfo meta = metaSnapshot.ContainsKey(ep.Id) ? metaSnapshot[ep.Id] : null;
                    _mediaGrid.Controls.Add(CreateEpisodeRowCard(ep, prog, meta, seasonEps, stageWidth));
                }
                return;
            }

            _lblPageSubheading.Text = orderedKeys.Count + " TV Shows (" + filtered.Count + " episodes)  |  Click any poster to open Seasons & Episodes";
            foreach (string key in orderedKeys)
            {
                _mediaGrid.Controls.Add(CreateShowPosterCard(key, displayNameByKey[key], groupsByKey[key], progSnapshot, metaSnapshot));
            }
        }

        private Panel CreateShowPosterCard(
            string seriesKey,
            string showName,
            List<MediaEntry> showItems,
            Dictionary<string, ItemProgress> progSnapshot,
            Dictionary<string, MediaMetadataInfo> metaSnapshot)
        {
            HashSet<int> seasons = new HashSet<int>();
            string remotePoster = "";
            string localPoster = "";
            double? rating = null;
            int watchedCount = 0;

            foreach (MediaEntry item in showItems)
            {
                seasons.Add(item.SeasonNumber.HasValue ? item.SeasonNumber.Value : 1);
                if (string.IsNullOrEmpty(localPoster) && !string.IsNullOrEmpty(item.PosterPath)) localPoster = item.PosterPath;
                MediaMetadataInfo m = metaSnapshot.ContainsKey(item.Id) ? metaSnapshot[item.Id] : null;
                if (m != null)
                {
                    if (string.IsNullOrEmpty(remotePoster))
                    {
                        if (!string.IsNullOrEmpty(m.SeriesPosterUrl)) remotePoster = m.SeriesPosterUrl;
                        else if (!string.IsNullOrEmpty(m.PosterUrl)) remotePoster = m.PosterUrl;
                    }
                    if (!rating.HasValue && m.CommunityRating.HasValue) rating = m.CommunityRating;
                }
                ItemProgress p = progSnapshot.ContainsKey(item.Id) ? progSnapshot[item.Id] : null;
                if (p != null && p.WatchStatus == "WATCHED") watchedCount++;
            }

            List<int> seasonList = new List<int>(seasons);
            seasonList.Sort();

            RoundedPanel card = new RoundedPanel();
            card.Size = new Size(196, 312);
            card.Margin = new Padding(8);
            card.BackColor = _surface;
            card.CornerRadius = 16;
            card.BorderColor = _border;
            card.TopAccentHeight = 0;
            card.Cursor = Cursors.Hand;

            Action openShow = delegate
            {
                _selectedSeriesKey = seriesKey;
                _selectedSeasonNumber = seasonList.Count > 0 ? (int?)seasonList[0] : null;
                RenderActiveTab();
            };

            CinemaPosterCanvas poster = new CinemaPosterCanvas();
            poster.Size = new Size(180, 234);
            poster.Location = new Point(8, 8);
            poster.AccentColor = _purple;
            poster.CategoryKind = "tv";
            poster.FallbackSubLabel = "TV SERIES";
            poster.BadgeTopRight = seasonList.Count + (seasonList.Count == 1 ? " SEASON" : " SEASONS");
            poster.BadgeTopRightBack = Color.FromArgb(215, 24, 22, 46);
            poster.BadgeTopRightFore = _purple;
            if (rating.HasValue && rating.Value > 0)
            {
                poster.BadgeTopLeft = string.Format("{0:0.0}", rating.Value);
            }
            if (showItems.Count > 0 && watchedCount > 0)
            {
                poster.ProgressRatio = (double)watchedCount / (double)showItems.Count;
                if (watchedCount >= showItems.Count) poster.IsWatchedDot = true;
            }
            poster.Click += delegate { openShow(); };

            Image localImg = CyberUiAssets.LoadImageUnlocked(localPoster);
            if (localImg != null)
            {
                poster.SetSourceImage(localImg);
                localImg.Dispose();
            }
            else if (!string.IsNullOrEmpty(remotePoster) && remotePoster.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                Image cached = TryGetOrFetchRemotePosterForCanvas(remotePoster, poster);
                if (cached != null) poster.SetSourceImage(cached);
            }

            Label lblTitle = new Label();
            lblTitle.Text = showName;
            lblTitle.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            lblTitle.ForeColor = _textPrimary;
            lblTitle.BackColor = Color.Transparent;
            lblTitle.Location = new Point(10, 248);
            lblTitle.Size = new Size(176, 36);
            lblTitle.Cursor = Cursors.Hand;
            lblTitle.Click += delegate { openShow(); };

            Label lblStats = new Label();
            lblStats.Text = showItems.Count + " Episodes  |  " + watchedCount + " Watched";
            lblStats.Font = new Font("Segoe UI", 8f, FontStyle.Bold);
            lblStats.ForeColor = _purple;
            lblStats.BackColor = Color.Transparent;
            lblStats.Location = new Point(10, 286);
            lblStats.Size = new Size(176, 18);
            lblStats.Cursor = Cursors.Hand;
            lblStats.Click += delegate { openShow(); };

            card.Click += delegate { openShow(); };
            card.Controls.Add(poster);
            card.Controls.Add(lblTitle);
            card.Controls.Add(lblStats);
            return card;
        }

        private static string GetEpisodeSpecificLocalArtworkPath(MediaEntry item)
        {
            if (item == null) return "";
            if (!string.IsNullOrEmpty(item.BackdropPath) && File.Exists(item.BackdropPath))
            {
                return item.BackdropPath;
            }
            if (!string.IsNullOrEmpty(item.PosterPath) && !string.IsNullOrEmpty(item.FilePath) && File.Exists(item.PosterPath))
            {
                string fileStem = Path.GetFileNameWithoutExtension(item.FilePath);
                string artStem = Path.GetFileNameWithoutExtension(item.PosterPath);
                if (!string.IsNullOrEmpty(fileStem) && !string.IsNullOrEmpty(artStem) &&
                    artStem.StartsWith(fileStem, StringComparison.OrdinalIgnoreCase))
                {
                    return item.PosterPath;
                }
            }
            return "";
        }

        private Panel CreateEpisodeRowCard(
            MediaEntry ep,
            ItemProgress prog,
            MediaMetadataInfo meta,
            List<MediaEntry> seasonPlaylist,
            int stageWidth)
        {
            string effTitle = (meta != null && !string.IsNullOrEmpty(meta.Title)) ? meta.Title : ep.Title;
            string effPlot = (meta != null && !string.IsNullOrEmpty(meta.Overview)) ? meta.Overview : "";
            string seriesPosterRef = meta != null ? (meta.SeriesPosterUrl ?? "") : "";
            string effArt = "";
            if (meta != null)
            {
                if (!string.IsNullOrEmpty(meta.BackdropUrl) &&
                    !string.Equals(meta.BackdropUrl, seriesPosterRef, StringComparison.OrdinalIgnoreCase))
                {
                    effArt = meta.BackdropUrl;
                }
                else if (!string.IsNullOrEmpty(meta.PosterUrl) &&
                    !string.Equals(meta.PosterUrl, seriesPosterRef, StringComparison.OrdinalIgnoreCase))
                {
                    effArt = meta.PosterUrl;
                }
            }
            double? effRating = meta != null ? meta.CommunityRating : null;
            bool isWatched = prog != null && prog.WatchStatus == "WATCHED";

            RoundedPanel row = new RoundedPanel();
            row.Size = new Size(stageWidth, 114);
            row.Margin = new Padding(6, 0, 6, 10);
            row.BackColor = _surface;
            row.CornerRadius = 16;
            row.BorderColor = isWatched ? Color.FromArgb(24, 96, 68) : _border;
            row.TopAccentHeight = 0;

            CinemaPosterCanvas thumb = new CinemaPosterCanvas();
            thumb.Size = new Size(168, 94);
            thumb.Location = new Point(10, 10);
            thumb.AccentColor = isWatched ? _green : _purple;
            thumb.CategoryKind = "tv";
            thumb.FallbackSubLabel = ep.EpisodeNumber.HasValue ? ("EP " + ep.EpisodeNumber.Value) : "EPISODE";
            thumb.IsWatchedDot = isWatched;
            if (prog != null && prog.DurationMs > 0 && prog.PlaybackPositionMs > 0)
            {
                thumb.ProgressRatio = (double)prog.PlaybackPositionMs / (double)prog.DurationMs;
            }
            thumb.Click += delegate { PlayMediaItem(ep, seasonPlaylist); };

            string epLocalThumbPath = GetEpisodeSpecificLocalArtworkPath(ep);
            if (!string.IsNullOrEmpty(effArt) && effArt.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                Image cachedThumb = TryGetOrFetchRemotePosterForCanvas(effArt, thumb);
                if (cachedThumb != null) thumb.SetSourceImage(cachedThumb);
            }
            else if (!string.IsNullOrEmpty(epLocalThumbPath))
            {
                Image localThumb = CyberUiAssets.LoadImageUnlocked(epLocalThumbPath);
                if (localThumb != null)
                {
                    thumb.SetSourceImage(localThumb);
                    localThumb.Dispose();
                }
            }

            string epCode = (ep.SeasonNumber.HasValue && ep.EpisodeNumber.HasValue)
                ? string.Format("S{0:00}E{1:00}", ep.SeasonNumber.Value, ep.EpisodeNumber.Value)
                : "Episode";

            Label lblEpTitle = new Label();
            lblEpTitle.Text = epCode + " - " + effTitle;
            lblEpTitle.Font = new Font("Segoe UI", 10.5f, FontStyle.Bold);
            lblEpTitle.ForeColor = _textPrimary;
            lblEpTitle.BackColor = Color.Transparent;
            lblEpTitle.Location = new Point(192, 12);
            lblEpTitle.Size = new Size(Math.Max(220, stageWidth - 492), 22);
            lblEpTitle.Cursor = Cursors.Hand;
            lblEpTitle.Click += delegate { ShowMediaDetailsDialog(ep); };

            Label lblEpMeta = new Label();
            lblEpMeta.Text = ep.CodecBadge +
                (effRating.HasValue ? ("  |  IMDb " + string.Format("{0:0.0}", effRating.Value)) : "") +
                (isWatched ? "  |  Watched" : "");
            lblEpMeta.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            lblEpMeta.ForeColor = isWatched ? _green : _cyan;
            lblEpMeta.BackColor = Color.Transparent;
            lblEpMeta.Location = new Point(192, 36);
            lblEpMeta.Size = new Size(Math.Max(220, stageWidth - 492), 18);

            Label lblEpPlot = new Label();
            lblEpPlot.Text = !string.IsNullOrEmpty(effPlot) ? effPlot : ("File: " + Path.GetFileName(ep.FilePath));
            lblEpPlot.Font = new Font("Segoe UI", 8.5f);
            lblEpPlot.ForeColor = _textSecondary;
            lblEpPlot.BackColor = Color.Transparent;
            lblEpPlot.Location = new Point(192, 58);
            lblEpPlot.Size = new Size(Math.Max(220, stageWidth - 492), 42);

            CyberPillButton btnPlay = CreatePillButton("Watch", _green, _bg, 92, 34, 17, _cyan);
            btnPlay.LeftGlyph = "play";
            btnPlay.GradientStartColor = _green;
            btnPlay.GradientEndColor = _cyan;
            btnPlay.Location = new Point(stageWidth - 284, 40);
            btnPlay.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnPlay.Click += delegate { PlayMediaItem(ep, seasonPlaylist); };

            CyberPillButton btnInfo = CreatePillButton("Info", _surfaceAlt, _textPrimary, 56, 34, 17, _border);
            btnInfo.Location = new Point(stageWidth - 184, 40);
            btnInfo.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnInfo.Click += delegate { ShowMediaDetailsDialog(ep); };

            CyberPillButton btnFix = CreatePillButton("Fix", _surfaceAlt, _cyan, 52, 34, 17, _border);
            btnFix.Location = new Point(stageWidth - 122, 40);
            btnFix.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnFix.Click += delegate { ShowFixMetadataDialog(ep); };

            CyberPillButton btnSeen = CreatePillButton("Seen", isWatched ? Color.FromArgb(16, 62, 46) : _surfaceAlt, isWatched ? _green : _textSecondary, 54, 34, 17, isWatched ? _green : _border);
            btnSeen.Location = new Point(stageWidth - 64, 40);
            btnSeen.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            btnSeen.Click += delegate
            {
                ToggleWatchedItem(ep.Id);
                RenderActiveTab();
            };

            row.Controls.Add(thumb);
            row.Controls.Add(lblEpTitle);
            row.Controls.Add(lblEpMeta);
            row.Controls.Add(lblEpPlot);
            row.Controls.Add(btnPlay);
            row.Controls.Add(btnInfo);
            row.Controls.Add(btnFix);
            row.Controls.Add(btnSeen);
            return row;
        }

        private void RenderHomeDashboard(List<MediaEntry> snapshot, Dictionary<string, ItemProgress> progSnapshot, Dictionary<string, MediaMetadataInfo> metaSnapshot)
        {
            int movies = 0;
            int tv = 0;
            int games = 0;
            int music = 0;
            foreach (MediaEntry e in snapshot)
            {
                MediaMetadataInfo m = metaSnapshot.ContainsKey(e.Id) ? metaSnapshot[e.Id] : null;
                string mt = (m != null && !string.IsNullOrEmpty(m.MediaType)) ? m.MediaType : e.MediaType;
                if (mt == "AUDIO") music++;
                else if (mt == "GAME") games++;
                else if (mt == "EPISODE" || mt == "SERIES") tv++;
                else movies++;
            }

            List<MediaEntry> spotlightCandidates = new List<MediaEntry>();
            foreach (MediaEntry e in snapshot)
            {
                MediaMetadataInfo m = metaSnapshot.ContainsKey(e.Id) ? metaSnapshot[e.Id] : null;
                string mt = (m != null && !string.IsNullOrEmpty(m.MediaType)) ? m.MediaType : e.MediaType;
                bool hasArt = !string.IsNullOrEmpty(e.PosterPath) || (m != null && (!string.IsNullOrEmpty(m.BackdropUrl) || !string.IsNullOrEmpty(m.PosterUrl) || !string.IsNullOrEmpty(m.SeriesPosterUrl)));
                if (hasArt && mt != "AUDIO") spotlightCandidates.Add(e);
            }
            if (spotlightCandidates.Count == 0 && snapshot.Count > 0)
            {
                int cap = Math.Min(8, snapshot.Count);
                for (int i = 0; i < cap; i++) spotlightCandidates.Add(snapshot[i]);
            }

            MediaEntry spotlightItem = null;
            MediaMetadataInfo spotlightMeta = null;
            ItemProgress spotlightProg = null;
            if (spotlightCandidates.Count > 0)
            {
                int safeIdx = ((_homeSpotlightIndex % spotlightCandidates.Count) + spotlightCandidates.Count) % spotlightCandidates.Count;
                spotlightItem = spotlightCandidates[safeIdx];
                spotlightMeta = metaSnapshot.ContainsKey(spotlightItem.Id) ? metaSnapshot[spotlightItem.Id] : null;
                spotlightProg = progSnapshot.ContainsKey(spotlightItem.Id) ? progSnapshot[spotlightItem.Id] : null;
            }

            int bandWidth = Math.Max(680, _mediaGrid.ClientSize.Width - 38);
            Panel topBand = new AuroraPanel();
            topBand.Size = new Size(bandWidth, 276);
            topBand.Margin = new Padding(4, 4, 4, 12);
            topBand.BackColor = _bg;

            // Featured Cinema Spotlight Hero Card
            RoundedPanel heroCard = new RoundedPanel();
            heroCard.Location = new Point(0, 0);
            heroCard.Size = new Size(Math.Max(420, bandWidth - 292), 270);
            heroCard.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            heroCard.BackColor = _surface;
            heroCard.CornerRadius = 20;
            heroCard.BorderColor = _border;
            heroCard.TopAccentHeight = 0;
            heroCard.ClipToRoundedRegion = true;

            Image heroArt = null;
            if (spotlightItem != null)
            {
                string spUrl = "";
                if (spotlightMeta != null)
                {
                    if (!string.IsNullOrEmpty(spotlightMeta.BackdropUrl)) spUrl = spotlightMeta.BackdropUrl;
                    else if (!string.IsNullOrEmpty(spotlightMeta.PosterUrl)) spUrl = spotlightMeta.PosterUrl;
                    else if (!string.IsNullOrEmpty(spotlightMeta.SeriesPosterUrl)) spUrl = spotlightMeta.SeriesPosterUrl;
                }
                Image rawArt = CyberUiAssets.LoadImageUnlocked(spotlightItem.PosterPath);
                if (rawArt == null && !string.IsNullOrEmpty(spUrl) && spUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                {
                    rawArt = TryGetOrFetchRemoteBanner(spUrl, heroCard);
                }
                if (rawArt != null)
                {
                    heroArt = CyberUiAssets.CreateCoverBitmap(rawArt, 380, 270);
                    if (string.IsNullOrEmpty(spUrl)) rawArt.Dispose();
                    if (heroArt != null) _cardBitmaps.Add(heroArt);
                }
            }

            heroCard.Paint += delegate(object s, PaintEventArgs pe)
            {
                Graphics g = pe.Graphics;
                g.SmoothingMode = SmoothingMode.AntiAlias;
                int w = heroCard.Width;
                int h = heroCard.Height;
                if (heroArt != null)
                {
                    int artW = Math.Min(380, w / 2 + 40);
                    Rectangle artRect = new Rectangle(w - artW, 0, artW, h);
                    g.DrawImage(heroArt, artRect);
                    using (LinearGradientBrush fade = new LinearGradientBrush(
                        new Rectangle(artRect.X - 2, 0, artW + 4, h),
                        _surface,
                        Color.FromArgb(40, 8, 12, 21),
                        LinearGradientMode.Horizontal))
                    {
                        g.FillRectangle(fade, artRect.X - 2, 0, artW + 4, h);
                    }
                }
                else
                {
                    CyberUiAssets.PaintRadialGlowPublic(g, w * 0.82f, h * 0.25f, 220f, Color.FromArgb(32, _cyan));
                    CyberUiAssets.PaintRadialGlowPublic(g, w * 0.18f, h * 0.85f, 180f, Color.FromArgb(24, _purple));
                }
            };

            if (spotlightItem != null)
            {
                string spTitle = (spotlightMeta != null && !string.IsNullOrEmpty(spotlightMeta.Title)) ? spotlightMeta.Title : spotlightItem.Title;
                if (!string.IsNullOrEmpty(spotlightItem.SeriesName) && spotlightItem.SeasonNumber.HasValue && spotlightItem.EpisodeNumber.HasValue)
                {
                    spTitle = spotlightItem.SeriesName + " - " + string.Format("S{0:00}E{1:00}", spotlightItem.SeasonNumber.Value, spotlightItem.EpisodeNumber.Value);
                }
                string spType = (spotlightMeta != null && !string.IsNullOrEmpty(spotlightMeta.MediaType)) ? spotlightMeta.MediaType : spotlightItem.MediaType;
                int? spYear = (spotlightMeta != null && spotlightMeta.ReleaseYear.HasValue) ? spotlightMeta.ReleaseYear : spotlightItem.ReleaseYear;
                double? spRate = spotlightMeta != null ? spotlightMeta.CommunityRating : null;
                string spOverview = (spotlightMeta != null && !string.IsNullOrEmpty(spotlightMeta.Overview))
                    ? spotlightMeta.Overview
                    : ((spotlightMeta != null && !string.IsNullOrEmpty(spotlightMeta.SeriesOverview))
                        ? spotlightMeta.SeriesOverview
                        : "Stream instantly on Windows, in the Website Player, or on Android over Wi-Fi.");
                bool isResume = spotlightProg != null && spotlightProg.PlaybackPositionMs > 5000 && spotlightProg.WatchStatus != "WATCHED";

                Label lblTag = new Label();
                lblTag.Text = isResume ? "CONTINUE WATCHING" : "FEATURED IN STUDIO";
                lblTag.Font = new Font("Consolas", 8f, FontStyle.Bold);
                lblTag.ForeColor = isResume ? _green : _cyan;
                lblTag.BackColor = Color.Transparent;
                lblTag.Location = new Point(24, 18);
                lblTag.AutoSize = true;

                Label lblHeroTitle = new Label();
                lblHeroTitle.Text = spTitle;
                lblHeroTitle.Font = new Font("Segoe UI", 17f, FontStyle.Bold);
                lblHeroTitle.ForeColor = _textPrimary;
                lblHeroTitle.BackColor = Color.Transparent;
                lblHeroTitle.Location = new Point(24, 42);
                lblHeroTitle.Size = new Size(Math.Max(260, heroCard.Width - 180), 38);

                List<string> spBits = new List<string>();
                if (spYear.HasValue) spBits.Add(spYear.Value.ToString());
                spBits.Add(spType);
                spBits.Add(spotlightItem.CodecBadge);
                if (spRate.HasValue && spRate.Value > 0) spBits.Add("IMDb " + string.Format("{0:0.0}", spRate.Value));
                Label lblSpMeta = new Label();
                lblSpMeta.Text = string.Join("  |  ", spBits.ToArray());
                lblSpMeta.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
                lblSpMeta.ForeColor = _sky;
                lblSpMeta.BackColor = Color.Transparent;
                lblSpMeta.Location = new Point(24, 84);
                lblSpMeta.Size = new Size(Math.Max(260, heroCard.Width - 180), 22);

                Label lblHeroSub = new Label();
                lblHeroSub.Text = spOverview;
                lblHeroSub.Font = new Font("Segoe UI", 9.5f);
                lblHeroSub.ForeColor = _textSecondary;
                lblHeroSub.BackColor = Color.Transparent;
                lblHeroSub.Location = new Point(24, 112);
                lblHeroSub.Size = new Size(Math.Max(260, heroCard.Width - 220), 66);

                CyberPillButton btnHeroPlay = CreatePillButton(isResume ? "Resume" : "Play Now", _green, _bg, 146, 38, 19, _cyan);
                btnHeroPlay.LeftGlyph = "play";
                btnHeroPlay.GradientStartColor = _green;
                btnHeroPlay.GradientEndColor = _cyan;
                btnHeroPlay.Location = new Point(24, 206);
                btnHeroPlay.Click += delegate { PlayMediaItem(spotlightItem, snapshot); };

                CyberPillButton btnHeroDetails = CreatePillButton("Details", _surfaceAlt, _textPrimary, 106, 38, 19, _border);
                btnHeroDetails.Location = new Point(180, 206);
                btnHeroDetails.Click += delegate { ShowMediaDetailsDialog(spotlightItem); };

                CyberPillButton btnHeroWeb = CreatePillButton("Web Player", _surfaceAlt, _sky, 116, 38, 19, _border);
                btnHeroWeb.LeftGlyph = "theater";
                btnHeroWeb.Location = new Point(296, 206);
                btnHeroWeb.Click += delegate { OpenItemInWebTheater(spotlightItem); };

                heroCard.Controls.Add(lblTag);
                heroCard.Controls.Add(lblHeroTitle);
                heroCard.Controls.Add(lblSpMeta);
                heroCard.Controls.Add(lblHeroSub);
                heroCard.Controls.Add(btnHeroPlay);
                heroCard.Controls.Add(btnHeroDetails);
                heroCard.Controls.Add(btnHeroWeb);

                if (spotlightCandidates.Count > 1)
                {
                    CyberPillButton btnPrevSpot = CreatePillButton("<", _surfaceAlt, _textPrimary, 32, 28, 14, _border);
                    btnPrevSpot.Location = new Point(heroCard.Width - 84, 16);
                    btnPrevSpot.Anchor = AnchorStyles.Top | AnchorStyles.Right;
                    btnPrevSpot.Click += delegate
                    {
                        _homeSpotlightIndex--;
                        RenderActiveTab();
                    };

                    CyberPillButton btnNextSpot = CreatePillButton(">", _surfaceAlt, _textPrimary, 32, 28, 14, _border);
                    btnNextSpot.Location = new Point(heroCard.Width - 46, 16);
                    btnNextSpot.Anchor = AnchorStyles.Top | AnchorStyles.Right;
                    btnNextSpot.Click += delegate
                    {
                        _homeSpotlightIndex++;
                        RenderActiveTab();
                    };

                    heroCard.Controls.Add(btnPrevSpot);
                    heroCard.Controls.Add(btnNextSpot);
                }
            }
            else
            {
                Label lblHeroTitle = new Label();
                lblHeroTitle.Text = _state.ServerName;
                lblHeroTitle.Font = new Font("Segoe UI", 18f, FontStyle.Bold);
                lblHeroTitle.ForeColor = _textPrimary;
                lblHeroTitle.BackColor = Color.Transparent;
                lblHeroTitle.Location = new Point(24, 24);
                lblHeroTitle.AutoSize = true;

                Label lblHeroSub = new Label();
                lblHeroSub.Text = "Your Obsidian Cinema Studio is ready.\nPoint LootStream at your Movies, TV Shows, Games, or Music folders to populate posters, IMDb ratings, and Wi-Fi streaming.";
                lblHeroSub.Font = new Font("Segoe UI", 9.5f);
                lblHeroSub.ForeColor = _textSecondary;
                lblHeroSub.BackColor = Color.Transparent;
                lblHeroSub.Location = new Point(24, 68);
                lblHeroSub.Size = new Size(Math.Max(260, heroCard.Width - 80), 60);

                CyberPillButton btnHeroAddFolder = CreatePillButton("+ Add Media Folder", _green, _bg, 168, 38, 19, _cyan);
                btnHeroAddFolder.GradientStartColor = _green;
                btnHeroAddFolder.GradientEndColor = _cyan;
                btnHeroAddFolder.Location = new Point(24, 206);
                btnHeroAddFolder.Click += delegate { AddFolder(); RenderActiveTab(); };

                CyberPillButton btnHeroSettings = CreatePillButton("Settings & HTTPS", _surfaceAlt, _purple, 152, 38, 19, _border);
                btnHeroSettings.LeftGlyph = "settings";
                btnHeroSettings.Location = new Point(202, 206);
                btnHeroSettings.Click += delegate { SwitchTab(AppTab.Settings); };

                heroCard.Controls.Add(lblHeroTitle);
                heroCard.Controls.Add(lblHeroSub);
                heroCard.Controls.Add(btnHeroAddFolder);
                heroCard.Controls.Add(btnHeroSettings);
            }

            // Embedded QR + 6-Digit Easy Wi-Fi Login Card
            RoundedPanel qrCard = new RoundedPanel();
            qrCard.Location = new Point(bandWidth - 278, 0);
            qrCard.Size = new Size(274, 270);
            qrCard.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            qrCard.BackColor = _surface;
            qrCard.CornerRadius = 20;
            qrCard.BorderColor = _border;
            qrCard.TopAccentHeight = 0;

            Label lblQrHdr = new Label();
            lblQrHdr.Text = "Easy Wi-Fi Android Login";
            lblQrHdr.Font = new Font("Segoe UI", 10f, FontStyle.Bold);
            lblQrHdr.ForeColor = _green;
            lblQrHdr.BackColor = Color.Transparent;
            lblQrHdr.TextAlign = ContentAlignment.MiddleCenter;
            lblQrHdr.Location = new Point(12, 12);
            lblQrHdr.Size = new Size(250, 22);

            _picHomeQr = new PictureBox();
            _picHomeQr.Size = new Size(116, 116);
            _picHomeQr.Location = new Point(79, 34);
            _picHomeQr.SizeMode = PictureBoxSizeMode.Zoom;
            _picHomeQr.BackColor = Color.White;
            _picHomeQr.Image = QrEncoder.RenderBitmap(GetQuickPairUri(), 4);

            _lblHomeQuickCode = new Label();
            _lblHomeQuickCode.Text = FormatSixDigitCode(_quickCode);
            _lblHomeQuickCode.Font = new Font("Consolas", 15.5f, FontStyle.Bold);
            _lblHomeQuickCode.ForeColor = _green;
            _lblHomeQuickCode.BackColor = Color.Transparent;
            _lblHomeQuickCode.TextAlign = ContentAlignment.MiddleCenter;
            _lblHomeQuickCode.Location = new Point(12, 155);
            _lblHomeQuickCode.Size = new Size(250, 26);

            _lblHomeLanUrl = new Label();
            _lblHomeLanUrl.Text = "LAN: " + GetLanUrl();
            _lblHomeLanUrl.Font = new Font("Consolas", 8.2f);
            _lblHomeLanUrl.ForeColor = _cyan;
            _lblHomeLanUrl.BackColor = Color.Transparent;
            _lblHomeLanUrl.TextAlign = ContentAlignment.MiddleCenter;
            _lblHomeLanUrl.Location = new Point(12, 182);
            _lblHomeLanUrl.Size = new Size(250, 18);

            _lblHomeTailscaleUrl = new Label();
            bool tsHomeOn = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
            _lblHomeTailscaleUrl.Text = (tsHomeOn && !string.IsNullOrEmpty(_tailscaleIpv4))
                ? ("Tailscale: " + _tailscaleIpv4)
                : (tsHomeOn ? "Tailscale: Checking..." : "Tailscale: Off");
            _lblHomeTailscaleUrl.Font = new Font("Consolas", 8.2f, FontStyle.Bold);
            _lblHomeTailscaleUrl.ForeColor = (tsHomeOn && !string.IsNullOrEmpty(_tailscaleIpv4)) ? _green : _textSecondary;
            _lblHomeTailscaleUrl.BackColor = Color.Transparent;
            _lblHomeTailscaleUrl.TextAlign = ContentAlignment.MiddleCenter;
            _lblHomeTailscaleUrl.Location = new Point(12, 202);
            _lblHomeTailscaleUrl.Size = new Size(250, 18);

            CyberPillButton btnHomeNewCode = CreatePillButton("New 6-Digit Code", _surfaceAlt, _cyan, 166, 30, 15, _border);
            btnHomeNewCode.Location = new Point(54, 226);
            btnHomeNewCode.Click += delegate { RefreshQuickCode(); };

            qrCard.Controls.Add(lblQrHdr);
            qrCard.Controls.Add(_picHomeQr);
            qrCard.Controls.Add(_lblHomeQuickCode);
            qrCard.Controls.Add(_lblHomeLanUrl);
            qrCard.Controls.Add(_lblHomeTailscaleUrl);
            qrCard.Controls.Add(btnHomeNewCode);

            topBand.Controls.Add(heroCard);
            topBand.Controls.Add(qrCard);
            _mediaGrid.Controls.Add(topBand);

            // Compact Category Strip Row
            FlowLayoutPanel statStrip = new FlowLayoutPanel();
            statStrip.Size = new Size(bandWidth, 74);
            statStrip.Margin = new Padding(4, 0, 4, 14);
            statStrip.BackColor = _bg;
            statStrip.WrapContents = true;
            statStrip.Controls.Add(CreateStatTile("Movies", movies.ToString(), _sky, "movie", delegate { SwitchTab(AppTab.Movies); }));
            statStrip.Controls.Add(CreateStatTile("TV Shows", tv.ToString(), _purple, "tv", delegate { SwitchTab(AppTab.TvShows); }));
            statStrip.Controls.Add(CreateStatTile("Games", games.ToString(), _gold, "game", delegate { SwitchTab(AppTab.Games); }));
            statStrip.Controls.Add(CreateStatTile("Music", music.ToString(), _green, "music", delegate { SwitchTab(AppTab.Music); }));
            _mediaGrid.Controls.Add(statStrip);

            // Section Title + Continue Watching / Search Results
            List<MediaEntry> homeItems = new List<MediaEntry>();
            string q = (_searchQuery ?? "").ToLowerInvariant();
            foreach (MediaEntry e in snapshot)
            {
                if (!string.IsNullOrEmpty(q))
                {
                    MediaMetadataInfo m = metaSnapshot.ContainsKey(e.Id) ? metaSnapshot[e.Id] : null;
                    string effTitle = (m != null && !string.IsNullOrEmpty(m.Title)) ? m.Title : e.Title;
                    bool hit = (effTitle ?? "").ToLowerInvariant().Contains(q) ||
                               (e.Title ?? "").ToLowerInvariant().Contains(q) ||
                               (e.Subtitle ?? "").ToLowerInvariant().Contains(q);
                    if (!hit) continue;
                }
                else
                {
                    ItemProgress p = progSnapshot.ContainsKey(e.Id) ? progSnapshot[e.Id] : null;
                    if (p == null || p.PlaybackPositionMs <= 5000 || p.WatchStatus == "WATCHED") continue;
                }
                homeItems.Add(e);
            }
            homeItems.Sort(delegate(MediaEntry a, MediaEntry b)
            {
                ItemProgress pa = progSnapshot.ContainsKey(a.Id) ? progSnapshot[a.Id] : null;
                ItemProgress pb = progSnapshot.ContainsKey(b.Id) ? progSnapshot[b.Id] : null;
                long la = pa != null ? pa.LastPlayedAt : 0L;
                long lb = pb != null ? pb.LastPlayedAt : 0L;
                if (la != lb) return lb.CompareTo(la);
                return b.AddedAt.CompareTo(a.AddedAt);
            });

            Label lblRecentHdr = new Label();
            lblRecentHdr.Text = string.IsNullOrEmpty(q) ? "Continue Watching" : "Search Results";
            lblRecentHdr.Font = new Font("Segoe UI", 13f, FontStyle.Bold);
            lblRecentHdr.ForeColor = _textPrimary;
            lblRecentHdr.BackColor = Color.Transparent;
            lblRecentHdr.Size = new Size(Math.Max(400, _mediaGrid.ClientSize.Width - 60), 28);
            lblRecentHdr.Margin = new Padding(6, 2, 6, 8);
            _mediaGrid.Controls.Add(lblRecentHdr);

            int maxHome = Math.Min(24, homeItems.Count);
            if (maxHome == 0)
            {
                RoundedPanel emptyHome = new RoundedPanel();
                emptyHome.Size = new Size(680, 100);
                emptyHome.BackColor = _surface;
                emptyHome.CornerRadius = 18;
                emptyHome.BorderColor = _border;
                emptyHome.Margin = new Padding(6);
                Label lblNone = new Label();
                if (snapshot.Count == 0)
                {
                    lblNone.Text = "Your library is empty. Click '+ Add Media Folder' above to point LootStream at your Movies, TV Shows, Games, or Music.";
                }
                else if (!string.IsNullOrEmpty(q))
                {
                    lblNone.Text = "No matching media files found for your search.";
                }
                else
                {
                    lblNone.Text = "Nothing in progress right now. Pick Movies, TV Shows, Games, or Music above to start watching.";
                }
                lblNone.ForeColor = _textSecondary;
                lblNone.BackColor = _surface;
                lblNone.Location = new Point(18, 34);
                lblNone.Size = new Size(640, 40);
                emptyHome.Controls.Add(lblNone);
                _mediaGrid.Controls.Add(emptyHome);
            }
            else
            {
                for (int i = 0; i < maxHome; i++)
                {
                    MediaEntry entry = homeItems[i];
                    ItemProgress prog = progSnapshot.ContainsKey(entry.Id) ? progSnapshot[entry.Id] : null;
                    MediaMetadataInfo meta = metaSnapshot.ContainsKey(entry.Id) ? metaSnapshot[entry.Id] : null;
                    _mediaGrid.Controls.Add(CreateMediaCard(entry, prog, meta, homeItems));
                }
            }
        }

        private Panel CreateStatTile(string label, string count, Color accent, string glyphKind, Action onClick)
        {
            RoundedPanel p = new RoundedPanel();
            p.Size = new Size(166, 66);
            p.Margin = new Padding(0, 0, 10, 4);
            p.BackColor = _surface;
            p.CornerRadius = 16;
            p.BorderColor = _border;
            p.TopAccentHeight = 0;
            p.Cursor = Cursors.Hand;

            Panel glyphBadge = new DoubleBufferedPanel();
            glyphBadge.Size = new Size(36, 36);
            glyphBadge.Location = new Point(12, 15);
            glyphBadge.BackColor = _surface;
            glyphBadge.Cursor = Cursors.Hand;
            glyphBadge.Paint += delegate(object s, PaintEventArgs pe)
            {
                pe.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
                using (SolidBrush br = new SolidBrush(Color.FromArgb(28, accent)))
                {
                    pe.Graphics.FillEllipse(br, 0, 0, 35, 35);
                }
                CyberUiAssets.DrawVectorGlyph(pe.Graphics, glyphKind, new RectangleF(8f, 8f, 20f, 20f), accent);
            };

            Label lblCount = new Label();
            lblCount.Text = count;
            lblCount.Font = new Font("Segoe UI", 14.5f, FontStyle.Bold);
            lblCount.ForeColor = _textPrimary;
            lblCount.BackColor = Color.Transparent;
            lblCount.Location = new Point(58, 10);
            lblCount.Size = new Size(96, 26);

            Label lblName = new Label();
            lblName.Text = label;
            lblName.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            lblName.ForeColor = accent;
            lblName.BackColor = Color.Transparent;
            lblName.Location = new Point(58, 36);
            lblName.Size = new Size(96, 18);

            EventHandler clickHandler = delegate { onClick(); };
            p.Click += clickHandler;
            glyphBadge.Click += clickHandler;
            lblCount.Click += clickHandler;
            lblName.Click += clickHandler;

            p.Controls.Add(glyphBadge);
            p.Controls.Add(lblCount);
            p.Controls.Add(lblName);
            return p;
        }

        private Panel CreateMediaCard(MediaEntry item, ItemProgress prog, MediaMetadataInfo meta, List<MediaEntry> playlistContext)
        {
            string effType = (meta != null && !string.IsNullOrEmpty(meta.MediaType)) ? meta.MediaType : item.MediaType;
            string effTitle = (meta != null && !string.IsNullOrEmpty(meta.Title)) ? meta.Title : item.Title;
            int? effYear = (meta != null && meta.ReleaseYear.HasValue) ? meta.ReleaseYear : item.ReleaseYear;
            double? effRating = meta != null ? meta.CommunityRating : null;
            string effRemotePoster = "";
            if (effType == "EPISODE")
            {
                string sRef = meta != null ? (meta.SeriesPosterUrl ?? "") : "";
                if (meta != null && !string.IsNullOrEmpty(meta.BackdropUrl) &&
                    !string.Equals(meta.BackdropUrl, sRef, StringComparison.OrdinalIgnoreCase))
                {
                    effRemotePoster = meta.BackdropUrl;
                }
                else if (meta != null && !string.IsNullOrEmpty(meta.PosterUrl) &&
                    !string.Equals(meta.PosterUrl, sRef, StringComparison.OrdinalIgnoreCase))
                {
                    effRemotePoster = meta.PosterUrl;
                }
            }
            else
            {
                effRemotePoster = (meta != null && !string.IsNullOrEmpty(meta.PosterUrl))
                    ? meta.PosterUrl
                    : (meta != null && !string.IsNullOrEmpty(meta.SeriesPosterUrl) ? meta.SeriesPosterUrl : "");
            }

            bool isAudio = effType == "AUDIO";
            bool isGame = effType == "GAME";
            bool isTv = effType == "EPISODE" || effType == "SERIES";
            Color accent = isAudio ? _green : (isGame ? _gold : (isTv ? _purple : _sky));
            string catKind = isAudio ? "music" : (isGame ? "game" : (isTv ? "tv" : "movie"));
            bool isFav = prog != null && prog.IsFavorite;
            bool isWatched = prog != null && prog.WatchStatus == "WATCHED";

            RoundedPanel card = new RoundedPanel();
            card.Size = new Size(196, 312);
            card.Margin = new Padding(8);
            card.BackColor = _surface;
            card.CornerRadius = 16;
            card.BorderColor = _border;
            card.TopAccentHeight = 0;

            CinemaPosterCanvas poster = new CinemaPosterCanvas();
            poster.Size = new Size(180, 234);
            poster.Location = new Point(8, 8);
            poster.AccentColor = accent;
            poster.CategoryKind = catKind;
            poster.FallbackSubLabel = isAudio ? "MUSIC" : (isGame ? "GAME" : (isTv ? "TV" : "MOVIE"));
            poster.IsFavoriteBadge = isFav;
            poster.IsWatchedDot = isWatched;
            poster.BadgeTopRight = item.CodecBadge;
            poster.BadgeTopRightBack = Color.FromArgb(210, 11, 16, 28);
            poster.BadgeTopRightFore = accent;
            if (effRating.HasValue && effRating.Value > 0)
            {
                poster.BadgeTopLeft = string.Format("{0:0.0}", effRating.Value);
            }
            if (prog != null && prog.DurationMs > 0 && prog.PlaybackPositionMs > 0)
            {
                poster.ProgressRatio = (double)prog.PlaybackPositionMs / (double)prog.DurationMs;
            }
            poster.Click += delegate { PlayMediaItem(item, playlistContext); };

            if (effType == "EPISODE")
            {
                string epLocal = GetEpisodeSpecificLocalArtworkPath(item);
                if (!string.IsNullOrEmpty(effRemotePoster) && effRemotePoster.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                {
                    Image cachedRemote = TryGetOrFetchRemotePosterForCanvas(effRemotePoster, poster);
                    if (cachedRemote != null) poster.SetSourceImage(cachedRemote);
                }
                else if (!string.IsNullOrEmpty(epLocal))
                {
                    Image localPoster = CyberUiAssets.LoadImageUnlocked(epLocal);
                    if (localPoster != null)
                    {
                        poster.SetSourceImage(localPoster);
                        localPoster.Dispose();
                    }
                }
            }
            else
            {
                Image localPoster = CyberUiAssets.LoadImageUnlocked(item.PosterPath);
                if (localPoster != null)
                {
                    poster.SetSourceImage(localPoster);
                    localPoster.Dispose();
                }
                else if (!string.IsNullOrEmpty(effRemotePoster) && effRemotePoster.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                {
                    Image cachedRemote = TryGetOrFetchRemotePosterForCanvas(effRemotePoster, poster);
                    if (cachedRemote != null) poster.SetSourceImage(cachedRemote);
                }
            }

            Label lblTitle = new Label();
            lblTitle.Text = effTitle;
            lblTitle.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            lblTitle.ForeColor = _textPrimary;
            lblTitle.BackColor = Color.Transparent;
            lblTitle.Location = new Point(10, 248);
            lblTitle.Size = new Size(176, 36);
            lblTitle.Cursor = Cursors.Hand;
            lblTitle.Click += delegate { ShowMediaDetailsDialog(item); };

            List<string> metaParts = new List<string>();
            if (effYear.HasValue) metaParts.Add(effYear.Value.ToString());
            if (item.SeasonNumber.HasValue && item.EpisodeNumber.HasValue)
            {
                metaParts.Add(string.Format("S{0:00}E{1:00}", item.SeasonNumber.Value, item.EpisodeNumber.Value));
            }
            if (meta != null && meta.Genres != null && meta.Genres.Count > 0) metaParts.Add(meta.Genres[0]);
            else if (!string.IsNullOrEmpty(item.Subtitle)) metaParts.Add(item.Subtitle);
            if (metaParts.Count == 0) metaParts.Add(FormatBytes(item.FileSizeBytes));

            Label lblSub = new Label();
            lblSub.Text = string.Join(" | ", metaParts.ToArray());
            lblSub.Font = new Font("Segoe UI", 8f);
            lblSub.ForeColor = isWatched ? _green : _textSecondary;
            lblSub.BackColor = Color.Transparent;
            lblSub.Location = new Point(10, 286);
            lblSub.Size = new Size(176, 18);
            lblSub.Cursor = Cursors.Hand;
            lblSub.Click += delegate { ShowMediaDetailsDialog(item); };

            ContextMenuStrip ctx = new ContextMenuStrip();
            ctx.BackColor = _surfaceAlt;
            ctx.ForeColor = _textPrimary;
            ToolStripMenuItem miPlay = new ToolStripMenuItem(isAudio ? "Listen Now" : "Play in Theater");
            miPlay.Click += delegate { PlayMediaItem(item, playlistContext); };
            ToolStripMenuItem miWeb = new ToolStripMenuItem("Open in Website Player");
            miWeb.Click += delegate { OpenItemInWebTheater(item); };
            ToolStripMenuItem miDetails = new ToolStripMenuItem("View Details & Synopsis");
            miDetails.Click += delegate { ShowMediaDetailsDialog(item); };
            ToolStripMenuItem miFix = new ToolStripMenuItem("Fix Match / Edit Metadata");
            miFix.Click += delegate { ShowFixMetadataDialog(item); };
            ToolStripMenuItem miFav = new ToolStripMenuItem(isFav ? "Remove Favorite" : "Add to Favorites");
            miFav.Click += delegate
            {
                ToggleFavoriteItem(item.Id);
                RenderActiveTab();
            };
            ToolStripMenuItem miWatched = new ToolStripMenuItem(isWatched ? "Mark as Unwatched" : "Mark as Watched");
            miWatched.Click += delegate
            {
                ToggleWatchedItem(item.Id);
                RenderActiveTab();
            };
            ctx.Items.Add(miPlay);
            ctx.Items.Add(miWeb);
            if (effType == "MOVIE" || effType == "EPISODE" || effType == "VIDEO")
            {
                string foundSubPath;
                string foundSubLbl;
                bool hasSub = FindSubtitleForItem(item.Id, item.FilePath, out foundSubPath, out foundSubLbl);
                ToolStripMenuItem miSub = new ToolStripMenuItem(hasSub ? "Manage Subtitles..." : "Create Subtitles...");
                miSub.Click += delegate { ShowSubtitleCreatorDialog(item); };
                ctx.Items.Add(miSub);
            }
            if (string.Equals(item.MediaType, "GAME", StringComparison.OrdinalIgnoreCase) || !string.IsNullOrEmpty(item.RomSystem))
            {
                ToolStripMenuItem miRetroArch = new ToolStripMenuItem("Launch in Native RetroArch");
                miRetroArch.Click += delegate
                {
                    string raErr;
                    if (!LaunchNativeRetroArch(item, "", "", out raErr))
                    {
                        MessageBox.Show(this, raErr, "RetroArch Core Loader", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    }
                };
                ctx.Items.Add(miRetroArch);
            }
            ctx.Items.Add(new ToolStripSeparator());
            ctx.Items.Add(miDetails);
            ctx.Items.Add(miFix);
            ctx.Items.Add(new ToolStripSeparator());
            ctx.Items.Add(miFav);
            ctx.Items.Add(miWatched);

            card.ContextMenuStrip = ctx;
            poster.ContextMenuStrip = ctx;
            lblTitle.ContextMenuStrip = ctx;
            lblSub.ContextMenuStrip = ctx;

            card.Controls.Add(poster);
            card.Controls.Add(lblTitle);
            card.Controls.Add(lblSub);
            return card;
        }

        private static string GetDiskImageCachePath(string url)
        {
            try
            {
                string cacheDir = Path.Combine(SelfInstaller.GetDefaultInstallDir(), "Cache", "Images");
                if (!Directory.Exists(cacheDir)) Directory.CreateDirectory(cacheDir);
                using (SHA256 sha = SHA256.Create())
                {
                    byte[] hash = sha.ComputeHash(Encoding.UTF8.GetBytes(url ?? ""));
                    StringBuilder sb = new StringBuilder(32);
                    for (int i = 0; i < Math.Min(16, hash.Length); i++)
                    {
                        sb.Append(hash[i].ToString("x2"));
                    }
                    return Path.Combine(cacheDir, sb.ToString() + ".img");
                }
            }
            catch
            {
                return null;
            }
        }

        private static Image ResizeBitmapForCard(Image raw, int maxW)
        {
            int targetW = Math.Min(maxW, Math.Max(180, raw.Width));
            int targetH = Math.Max(140, (int)(((double)targetW * raw.Height) / Math.Max(1, raw.Width)));
            return new Bitmap(raw, new Size(targetW, targetH));
        }

        private Image FetchOrGetCachedRemoteImage(string url, Action<Image> onLoadedUi)
        {
            if (string.IsNullOrEmpty(url)) return null;
            string fetchUrl = ResizeImdbImage(url, false);
            if (string.IsNullOrEmpty(fetchUrl)) fetchUrl = url;

            lock (_syncLock)
            {
                Image cached;
                if (_remotePosterCache.TryGetValue(fetchUrl, out cached) && cached != null)
                {
                    return cached;
                }
                if (_remotePosterInFlight.Contains(fetchUrl)) return null;
                _remotePosterInFlight.Add(fetchUrl);
            }

            ThreadPool.QueueUserWorkItem(delegate(object state)
            {
                Image loadedImg = null;
                string diskPath = GetDiskImageCachePath(fetchUrl);
                try
                {
                    if (!string.IsNullOrEmpty(diskPath) && File.Exists(diskPath))
                    {
                        byte[] cachedBytes = File.ReadAllBytes(diskPath);
                        if (cachedBytes != null && cachedBytes.Length > 128)
                        {
                            using (MemoryStream ms = new MemoryStream(cachedBytes))
                            using (Image rawDisk = Image.FromStream(ms))
                            {
                                loadedImg = ResizeBitmapForCard(rawDisk, 440);
                            }
                        }
                    }
                }
                catch
                {
                    loadedImg = null;
                }

                if (loadedImg == null)
                {
                    try
                    {
                        ServicePointManager.SecurityProtocol |= (SecurityProtocolType)3072;
                        HttpWebRequest req = (HttpWebRequest)WebRequest.Create(fetchUrl);
                        req.Method = "GET";
                        req.Timeout = 4500;
                        req.UserAgent = "LootStream-WindowsHost/1.2";
                        using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
                        using (Stream st = resp.GetResponseStream())
                        using (MemoryStream msNet = new MemoryStream())
                        {
                            st.CopyTo(msNet);
                            byte[] imgBytes = msNet.ToArray();
                            if (imgBytes.Length > 128)
                            {
                                if (!string.IsNullOrEmpty(diskPath))
                                {
                                    try { File.WriteAllBytes(diskPath, imgBytes); } catch { }
                                }
                                using (MemoryStream msDecode = new MemoryStream(imgBytes))
                                using (Image raw = Image.FromStream(msDecode))
                                {
                                    loadedImg = ResizeBitmapForCard(raw, 440);
                                }
                            }
                        }
                    }
                    catch
                    {
                        loadedImg = null;
                    }
                }

                lock (_syncLock)
                {
                    _remotePosterInFlight.Remove(fetchUrl);
                    if (loadedImg != null && !_remotePosterCache.ContainsKey(fetchUrl))
                    {
                        if (_remotePosterCache.Count >= 360)
                        {
                            int evictCount = Math.Min(80, _remotePosterOrder.Count);
                            for (int i = 0; i < evictCount; i++)
                            {
                                string oldKey = _remotePosterOrder[0];
                                _remotePosterOrder.RemoveAt(0);
                                _remotePosterCache.Remove(oldKey);
                            }
                        }
                        _remotePosterCache[fetchUrl] = loadedImg;
                        _remotePosterOrder.Add(fetchUrl);
                    }
                }

                if (loadedImg != null && onLoadedUi != null)
                {
                    RunOnUi(delegate
                    {
                        try { onLoadedUi(loadedImg); } catch { }
                    });
                }
            });
            return null;
        }

        private Image TryGetOrFetchRemotePosterForCanvas(string url, CinemaPosterCanvas targetCanvas)
        {
            return FetchOrGetCachedRemoteImage(url, delegate(Image loadedImg)
            {
                if (targetCanvas != null && !targetCanvas.IsDisposed)
                {
                    targetCanvas.SetSourceImage(loadedImg);
                }
            });
        }

        private Image TryGetOrFetchRemoteBanner(string url, Panel targetPanel)
        {
            return FetchOrGetCachedRemoteImage(url, delegate(Image loadedImg)
            {
                if (targetPanel != null && !targetPanel.IsDisposed)
                {
                    targetPanel.Invalidate();
                }
            });
        }

        private Image TryGetOrFetchRemotePoster(string url, PictureBox targetPic, Label placeholderGlyph)
        {
            return FetchOrGetCachedRemoteImage(url, delegate(Image loadedImg)
            {
                if (targetPic != null && !targetPic.IsDisposed)
                {
                    targetPic.Image = loadedImg;
                    if (placeholderGlyph != null && !placeholderGlyph.IsDisposed)
                    {
                        placeholderGlyph.Visible = false;
                    }
                }
            });
        }

        private static string FormatBytes(long bytes)
        {
            if (bytes <= 0) return "";
            string[] units = new string[] { "B", "KB", "MB", "GB", "TB" };
            double val = bytes;
            int idx = 0;
            while (val >= 1024.0 && idx < units.Length - 1)
            {
                val /= 1024.0;
                idx++;
            }
            return idx >= 2 ? string.Format("{0:0.0} {1}", val, units[idx]) : string.Format("{0:0} {1}", val, units[idx]);
        }

        private static string FormatSeconds(double seconds)
        {
            if (seconds < 0 || double.IsNaN(seconds) || double.IsInfinity(seconds)) seconds = 0;
            int total = (int)seconds;
            int h = total / 3600;
            int m = (total % 3600) / 60;
            int s = total % 60;
            return h > 0 ? string.Format("{0}:{1:00}:{2:00}", h, m, s) : string.Format("{0}:{1:00}", m, s);
        }

        private string GetActiveScheme()
        {
            return _httpsActive ? "https" : "http";
        }

        private string GetLocalWebBaseUrl()
        {
            return GetActiveScheme() + "://127.0.0.1:" + _state.Port;
        }

        private void OpenItemInWebTheater(MediaEntry item)
        {
            string url = GetLocalWebBaseUrl() + "/";
            if (item != null)
            {
                double resumeSec = 0.0;
                if (_currentItem != null && _currentItem.Id == item.Id)
                {
                    resumeSec = _lastLoadResumeSec;
                    int ps;
                    double pos;
                    double dur;
                    ActiveGetSnapshot(out ps, out pos, out dur);
                    if (pos > 2.0) resumeSec = pos;
                }
                else
                {
                    lock (_syncLock)
                    {
                        ItemProgress prog;
                        if (_state.Progress.TryGetValue(item.Id, out prog) && prog != null && prog.PlaybackPositionMs > 5000)
                        {
                            resumeSec = prog.PlaybackPositionMs / 1000.0;
                        }
                    }
                }
                url += "#play=" + Uri.EscapeDataString(item.Id);
                if (resumeSec > 2.0)
                {
                    url += "&t=" + ((int)Math.Floor(resumeSec)).ToString();
                }
            }
            AppendLog("Opening LootStream Website Player: " + url);
            try
            {
                Process.Start(new ProcessStartInfo { FileName = url, UseShellExecute = true });
            }
            catch { }
        }

        private void OpenCurrentInWebTheater()
        {
            OpenItemInWebTheater(_currentItem);
        }

        private void TriggerAutoWebTheaterFallback(string reason)
        {
            if (_currentItem == null) return;
            bool allowAuto = (!_state.AutoWebFallbackOnDecodeFail.HasValue || _state.AutoWebFallbackOnDecodeFail.Value);
            string cleanReason = string.IsNullOrEmpty(reason) ? "Built-in Windows decoder failed to display video" : reason;

            if (_lblFallbackReason != null)
            {
                _lblFallbackReason.Text = allowAuto
                    ? (cleanReason + " -> Automatically launched Website Player")
                    : cleanReason;
            }
            if (_lblTheaterSub != null)
            {
                _lblTheaterSub.Text = allowAuto
                    ? ("Switched to Website Player  |  " + _currentItem.CodecBadge)
                    : ("Decoder failed  |  " + _currentItem.CodecBadge);
            }
            if (_wpfHost != null)
            {
                _wpfHost.StopPlayback();
                _wpfHost.Visible = false;
            }
            if (_wmpHost != null)
            {
                _wmpHost.StopPlayback();
                _wmpHost.Visible = false;
            }
            if (_audioStagePanel != null) _audioStagePanel.Visible = false;
            if (_wmpFallbackPanel != null)
            {
                _wmpFallbackPanel.Visible = true;
                _wmpFallbackPanel.BringToFront();
            }
            _btnTheaterPlayPause.Text = "Play";
            _btnMiniPlayPause.Text = "Play";

            if (allowAuto && !_autoWebFallbackTriggeredForCurrent)
            {
                _autoWebFallbackTriggeredForCurrent = true;
                AppendLog("Auto website-player fallback triggered for " + _currentItem.Title + " (" + cleanReason + ")");
                OpenCurrentInWebTheater();
            }
        }

        private void TryFallbackToLegacyWmp()
        {
            if (_currentItem == null) return;
            _useWpfEngine = false;
            if (_wpfHost != null)
            {
                _wpfHost.StopPlayback();
                _wpfHost.Visible = false;
            }
            bool ok = (_wmpHost != null && _wmpHost.TryLoad(_currentItem.FilePath, _lastLoadResumeSec));
            if (ok)
            {
                _wmpHost.SetVolume(_volumeBar != null ? _volumeBar.Value : 85);
                _wmpHost.SetMute(_isMuted);
                _wmpFallbackPanel.Visible = false;
                if (_currentItem.MediaType != "AUDIO")
                {
                    _wmpHost.Visible = true;
                    _wmpHost.BringToFront();
                }
                else
                {
                    _audioStagePanel.Visible = true;
                    _audioStagePanel.BringToFront();
                }
                AppendLog("Switched playback to Legacy Windows Media Player engine.");
            }
            else
            {
                string reason = "";
                if (_wpfHost != null && !string.IsNullOrEmpty(_wpfHost.LastError)) reason = "WPF: " + _wpfHost.LastError;
                if (_wmpHost != null && !string.IsNullOrEmpty(_wmpHost.LastError))
                {
                    if (!string.IsNullOrEmpty(reason)) reason += "  |  ";
                    reason += "WMP: " + _wmpHost.LastError;
                }
                TriggerAutoWebTheaterFallback(reason);
            }
        }

        private void ActiveGetSnapshot(out int playState, out double positionSec, out double durationSec)
        {
            if (_useWpfEngine && _wpfHost != null)
            {
                _wpfHost.GetStateSnapshot(out playState, out positionSec, out durationSec);
                return;
            }
            if (_wmpHost != null)
            {
                _wmpHost.GetStateSnapshot(out playState, out positionSec, out durationSec);
                return;
            }
            playState = 0;
            positionSec = 0.0;
            durationSec = 0.0;
        }

        private void PlayMediaItem(MediaEntry item, List<MediaEntry> playlistContext)
        {
            if (item == null || !File.Exists(item.FilePath))
            {
                AppendLog("Media file missing on disk: " + (item != null ? item.FilePath : ""));
                return;
            }

            PersistCurrentPlaybackProgress(false);

            _currentItem = item;
            _activeDesktopWatchSessionId = Guid.NewGuid().ToString("N").Substring(0, 10);
            _lastDesktopWatchSampleUtcMs = ToUnixMs(DateTime.UtcNow);
            _activePlaylist = playlistContext != null && playlistContext.Count > 0
                ? new List<MediaEntry>(playlistContext)
                : new List<MediaEntry> { item };

            double resumeSec = 0.0;
            lock (_syncLock)
            {
                ItemProgress prog;
                if (_state.Progress.TryGetValue(item.Id, out prog) && prog != null)
                {
                    if (prog.PlaybackPositionMs > 5000 && (prog.DurationMs <= 0 || prog.PlaybackPositionMs < prog.DurationMs - 10000))
                    {
                        resumeSec = prog.PlaybackPositionMs / 1000.0;
                    }
                    prog.LastPlayedAt = ToUnixMs(DateTime.UtcNow);
                    if (string.IsNullOrEmpty(prog.WatchStatus) || prog.WatchStatus == "UNWATCHED")
                    {
                        prog.WatchStatus = "IN_PROGRESS";
                    }
                    SaveState();
                }
                else
                {
                    _state.Progress[item.Id] = new ItemProgress
                    {
                        WatchStatus = "IN_PROGRESS",
                        LastPlayedAt = ToUnixMs(DateTime.UtcNow)
                    };
                    SaveState();
                }
            }

            _lblTheaterTitle.Text = item.Title;
            _lblTheaterSub.Text = string.Format("{0}  |  {1}  |  {2}", item.MediaType, item.CodecBadge, item.Subtitle ?? "");
            _lblMiniNowPlaying.Text = "Now Playing: " + item.Title;
            _btnTheaterPlayPause.Text = "Pause";
            _btnMiniPlayPause.Text = "Pause";

            bool isAudio = item.MediaType == "AUDIO";
            string itemExt = Path.GetExtension(item.FilePath) ?? "";
            bool isRomGame = !string.IsNullOrEmpty(item.RomSystem) ||
                string.Equals(itemExt, ".nes", StringComparison.OrdinalIgnoreCase) ||
                string.Equals(itemExt, ".sfc", StringComparison.OrdinalIgnoreCase) ||
                string.Equals(itemExt, ".smc", StringComparison.OrdinalIgnoreCase) ||
                string.Equals(itemExt, ".zip", StringComparison.OrdinalIgnoreCase);

            _audioStagePanel.Visible = isAudio;
            if (isAudio)
            {
                _lblAudioStageTitle.Text = item.Title;
                _lblAudioStageSub.Text = (item.Subtitle ?? "Music") + "  |  " + item.CodecBadge;
                if (_picAudioArt.Image != null)
                {
                    _picAudioArt.Image.Dispose();
                    _picAudioArt.Image = null;
                }
                _picAudioArt.Image = CyberUiAssets.LoadImageUnlocked(item.PosterPath);
            }

            SwitchTab(AppTab.Theater);
            UpdateTheaterActionBadges();

            _lastLoadResumeSec = resumeSec;
            _triedWmpFallbackForCurrent = false;
            _autoWebFallbackTriggeredForCurrent = false;
            if (_wmpHost != null) _wmpHost.StopPlayback();
            if (_wpfHost != null) _wpfHost.StopPlayback();

            if (isRomGame)
            {
                bool preferNativeRa = _state.PreferNativeRetroArch.HasValue && _state.PreferNativeRetroArch.Value;
                if (preferNativeRa)
                {
                    string raErr;
                    if (LaunchNativeRetroArch(item, "", "", out raErr))
                    {
                        if (_lblFallbackReason != null)
                        {
                            _lblFallbackReason.Text = "Playing " + (item.CodecBadge ?? "ROM") + " in Desktop Native RetroArch.";
                        }
                        _wmpFallbackPanel.Visible = true;
                        _wmpFallbackPanel.BringToFront();
                        return;
                    }
                    AppendLog("Native RetroArch unavailable (" + raErr + "); falling back to Web Arcade.");
                }
            }

            if (isRomGame || (!isAudio && _state.PreferWebTheaterPlayer.HasValue && _state.PreferWebTheaterPlayer.Value))
            {
                _autoWebFallbackTriggeredForCurrent = true;
                if (_lblFallbackReason != null)
                {
                    _lblFallbackReason.Text = isRomGame
                        ? ("Playing " + (item.CodecBadge ?? "ROM") + " game in Web Arcade RetroArch Core Loader (Keyboard + Gamepad ready).")
                        : "Website Player preference active - launched in browser.";
                }
                _wmpFallbackPanel.Visible = true;
                _wmpFallbackPanel.BringToFront();
                OpenCurrentInWebTheater();
                return;
            }

            bool started = false;
            if (_wpfHost != null && _wpfHost.IsAvailable)
            {
                _useWpfEngine = true;
                started = _wpfHost.TryLoad(item.FilePath, resumeSec);
                if (started)
                {
                    _wpfHost.SetVolume(_volumeBar != null ? _volumeBar.Value : 85);
                    _wpfHost.SetMute(_isMuted);
                }
            }
            if (!started)
            {
                _triedWmpFallbackForCurrent = true;
                _useWpfEngine = false;
                started = (_wmpHost != null && _wmpHost.TryLoad(item.FilePath, resumeSec));
                if (started)
                {
                    _wmpHost.SetVolume(_volumeBar != null ? _volumeBar.Value : 85);
                    _wmpHost.SetMute(_isMuted);
                }
            }

            if (!started)
            {
                string failReason = (_wpfHost != null && !string.IsNullOrEmpty(_wpfHost.LastError))
                    ? _wpfHost.LastError
                    : (_wmpHost != null && !string.IsNullOrEmpty(_wmpHost.LastError) ? _wmpHost.LastError : "Windows could not decode this media format");
                TriggerAutoWebTheaterFallback(failReason);
                return;
            }

            _wmpFallbackPanel.Visible = false;
            if (isAudio)
            {
                if (_wpfHost != null) _wpfHost.Visible = _useWpfEngine;
                if (_wmpHost != null) _wmpHost.Visible = !_useWpfEngine;
                _audioStagePanel.BringToFront();
            }
            else if (_useWpfEngine && _wpfHost != null)
            {
                if (_wmpHost != null) _wmpHost.Visible = false;
                _wpfHost.Visible = true;
                _wpfHost.BringToFront();
            }
            else if (_wmpHost != null)
            {
                if (_wpfHost != null) _wpfHost.Visible = false;
                _wmpHost.Visible = true;
                _wmpHost.BringToFront();
            }

            AppendLog("Playing in desktop app (" + (_useWpfEngine ? "MediaFoundation" : "WMP") + "): " + item.Title);
        }

        private void TogglePlayPauseCurrent()
        {
            if (_currentItem == null) return;
            int ps;
            double pos;
            double dur;
            ActiveGetSnapshot(out ps, out pos, out dur);
            if (ps == 3)
            {
                if (_useWpfEngine && _wpfHost != null) _wpfHost.Pause();
                else if (_wmpHost != null) _wmpHost.Pause();
                _btnTheaterPlayPause.Text = "Play";
                _btnMiniPlayPause.Text = "Play";
                PersistCurrentPlaybackProgress(false);
            }
            else
            {
                if (_useWpfEngine && _wpfHost != null) _wpfHost.Play();
                else if (_wmpHost != null) _wmpHost.Play();
                _btnTheaterPlayPause.Text = "Pause";
                _btnMiniPlayPause.Text = "Pause";
            }
        }

        private void StopCurrentPlayback()
        {
            PersistCurrentPlaybackProgress(false);
            if (_wpfHost != null)
            {
                _wpfHost.StopPlayback();
                _wpfHost.Visible = false;
            }
            if (_wmpHost != null)
            {
                _wmpHost.StopPlayback();
                _wmpHost.Visible = false;
            }
            _currentItem = null;
            _activeDesktopWatchSessionId = "";
            _lastDesktopWatchSampleUtcMs = 0;
            _autoWebFallbackTriggeredForCurrent = false;
            _audioStagePanel.Visible = false;
            _wmpFallbackPanel.Visible = false;
            _seekBar.Value = 0;
            _lblTheaterTime.Text = "0:00 / 0:00";
            _btnTheaterPlayPause.Text = "Play";
            UpdateMiniPlayerVisibility();
        }

        private void SeekRelative(double deltaSec)
        {
            if (_currentItem == null) return;
            int ps;
            double pos;
            double dur;
            ActiveGetSnapshot(out ps, out pos, out dur);
            double next = Math.Max(0.0, pos + deltaSec);
            if (dur > 0) next = Math.Min(dur, next);
            if (_useWpfEngine && _wpfHost != null) _wpfHost.SeekToSeconds(next);
            else if (_wmpHost != null) _wmpHost.SeekToSeconds(next);
        }

        private void SeekFromTrackBar()
        {
            if (_currentItem == null) return;
            int ps;
            double pos;
            double dur;
            ActiveGetSnapshot(out ps, out pos, out dur);
            if (dur > 0)
            {
                double target = ((double)_seekBar.Value / 1000.0) * dur;
                if (_useWpfEngine && _wpfHost != null) _wpfHost.SeekToSeconds(target);
                else if (_wmpHost != null) _wmpHost.SeekToSeconds(target);
            }
        }

        private void PlayAdjacentItem(int delta)
        {
            if (_currentItem == null || _activePlaylist.Count == 0) return;
            int idx = _activePlaylist.FindIndex(delegate(MediaEntry e) { return e.Id == _currentItem.Id; });
            if (idx < 0) return;
            int nextIdx = idx + delta;
            if (nextIdx >= 0 && nextIdx < _activePlaylist.Count)
            {
                PlayMediaItem(_activePlaylist[nextIdx], _activePlaylist);
            }
        }

        private void ToggleFullscreen()
        {
            _isFullscreen = !_isFullscreen;
            if (_isFullscreen)
            {
                _savedBorderStyle = this.FormBorderStyle;
                _savedWindowState = this.WindowState;
                _topBar.Visible = false;
                _sidebar.Visible = false;
                _miniPlayerBar.Visible = false;
                this.FormBorderStyle = FormBorderStyle.None;
                this.WindowState = FormWindowState.Maximized;
                _btnTheaterFullscreen.Text = "Exit Fullscreen";
            }
            else
            {
                this.FormBorderStyle = _savedBorderStyle;
                this.WindowState = _savedWindowState == FormWindowState.Maximized ? FormWindowState.Maximized : FormWindowState.Normal;
                _topBar.Visible = true;
                _sidebar.Visible = true;
                _btnTheaterFullscreen.Text = "Fullscreen";
                UpdateMiniPlayerVisibility();
            }
        }

        private void OnPlaybackTick()
        {
            if (_currentItem == null) return;
            if (_useWpfEngine && (_wpfHost == null || !_wpfHost.IsAvailable)) return;
            if (!_useWpfEngine && (_wmpHost == null || !_wmpHost.IsAvailable)) return;

            // Detect Windows decoder / video display failures (0x0 video, MediaFailed, WMP Error, or hang)
            if (_currentItem.MediaType != "AUDIO" && !_autoWebFallbackTriggeredForCurrent && (_wmpFallbackPanel == null || !_wmpFallbackPanel.Visible))
            {
                if (_useWpfEngine && _wpfHost != null)
                {
                    bool wpfOpened;
                    bool wpfFailed;
                    bool wpfHasVideo;
                    int vw;
                    int vh;
                    double elapsed;
                    _wpfHost.GetVideoHealth(out wpfOpened, out wpfFailed, out wpfHasVideo, out vw, out vh, out elapsed);
                    if (wpfFailed)
                    {
                        if (!_triedWmpFallbackForCurrent)
                        {
                            _triedWmpFallbackForCurrent = true;
                            TryFallbackToLegacyWmp();
                        }
                        else
                        {
                            TriggerAutoWebTheaterFallback(_wpfHost.LastError);
                        }
                        return;
                    }
                    if (wpfOpened && (!wpfHasVideo || vw <= 0 || vh <= 0) && elapsed >= 1.2)
                    {
                        if (!_triedWmpFallbackForCurrent)
                        {
                            _triedWmpFallbackForCurrent = true;
                            AppendLog("WPF decoder opened audio without video frames (" + vw + "x" + vh + ") -> trying WMP");
                            TryFallbackToLegacyWmp();
                        }
                        else
                        {
                            TriggerAutoWebTheaterFallback("Video track could not be rendered by Windows decoder (0x0 pixels)");
                        }
                        return;
                    }
                    if (!wpfOpened && elapsed >= 4.8)
                    {
                        if (!_triedWmpFallbackForCurrent)
                        {
                            _triedWmpFallbackForCurrent = true;
                            AppendLog("WPF decoder timed out -> trying Legacy WMP");
                            TryFallbackToLegacyWmp();
                        }
                        else
                        {
                            TriggerAutoWebTheaterFallback("Windows built-in decoder timed out opening video stream");
                        }
                        return;
                    }
                }
                else if (!_useWpfEngine && _wmpHost != null)
                {
                    int wmpPs;
                    int vw;
                    int vh;
                    double elapsed;
                    string wmpErr;
                    _wmpHost.GetVideoHealth(out wmpPs, out vw, out vh, out elapsed, out wmpErr);
                    if (!string.IsNullOrEmpty(wmpErr) && elapsed >= 0.4)
                    {
                        TriggerAutoWebTheaterFallback("WMP decoder error: " + wmpErr);
                        return;
                    }
                    if (wmpPs == 3 && (vw <= 0 || vh <= 0) && elapsed >= 1.4)
                    {
                        TriggerAutoWebTheaterFallback("WMP could not display video frames (0x0 pixels)");
                        return;
                    }
                    if ((wmpPs == 0 || wmpPs == 9 || wmpPs == 10) && elapsed >= 5.2)
                    {
                        TriggerAutoWebTheaterFallback("Legacy WMP decoder timed out or rejected codec");
                        return;
                    }
                }
            }

            int ps;
            double pos;
            double dur;
            ActiveGetSnapshot(out ps, out pos, out dur);

            if (dur > 0 && !_isSeekingDrag)
            {
                int val = Math.Max(0, Math.Min(1000, (int)((pos / dur) * 1000.0)));
                _seekBar.Value = val;
            }
            _lblTheaterTime.Text = FormatSeconds(pos) + " / " + FormatSeconds(dur);

            if (ps == 3)
            {
                _btnTheaterPlayPause.Text = "Pause";
                _btnMiniPlayPause.Text = "Pause";
            }
            else if (ps == 2)
            {
                _btnTheaterPlayPause.Text = "Play";
                _btnMiniPlayPause.Text = "Play";
            }

            long nowMs = ToUnixMs(DateTime.UtcNow);
            if (ps == 3 && nowMs - _lastProgressPersistMs >= 4000)
            {
                _lastProgressPersistMs = nowMs;
                PersistCurrentPlaybackProgress(false);
            }

            if (ps == 8) // MediaEnded
            {
                PersistCurrentPlaybackProgress(true);
                int idx = _activePlaylist.FindIndex(delegate(MediaEntry e) { return e.Id == _currentItem.Id; });
                if (idx >= 0 && idx + 1 < _activePlaylist.Count)
                {
                    PlayMediaItem(_activePlaylist[idx + 1], _activePlaylist);
                }
            }
        }

        private void PersistCurrentPlaybackProgress(bool markWatched)
        {
            if (_currentItem == null) return;
            int ps;
            double pos;
            double dur;
            ActiveGetSnapshot(out ps, out pos, out dur);
            long posMs = (long)(Math.Max(0.0, pos) * 1000.0);
            long durMs = (long)(Math.Max(0.0, dur) * 1000.0);

            lock (_syncLock)
            {
                ItemProgress prog;
                if (!_state.Progress.TryGetValue(_currentItem.Id, out prog) || prog == null)
                {
                    prog = new ItemProgress();
                    _state.Progress[_currentItem.Id] = prog;
                }
                if (posMs > 0) prog.PlaybackPositionMs = posMs;
                if (durMs > 0) prog.DurationMs = durMs;
                if (markWatched || (durMs > 0 && posMs > (long)(durMs * 0.92)))
                {
                    prog.WatchStatus = "WATCHED";
                    if (markWatched) prog.PlayCount++;
                }
                else if (posMs > 2000 && prog.WatchStatus != "WATCHED")
                {
                    prog.WatchStatus = "IN_PROGRESS";
                }
                prog.LastPlayedAt = ToUnixMs(DateTime.UtcNow);
                long nowUtcMs = ToUnixMs(DateTime.UtcNow);
                if ((ps == 3 || markWatched) && _lastDesktopWatchSampleUtcMs > 0)
                {
                    long deltaMs = nowUtcMs - _lastDesktopWatchSampleUtcMs;
                    if (deltaMs > 0 && deltaMs <= 30000)
                    {
                        HostProfileInfo activeProf = GetActiveProfile();
                        DateTime nowLoc = DateTime.Now;
                        string deskEvtId = !string.IsNullOrEmpty(_activeDesktopWatchSessionId)
                            ? ("desk_" + _activeDesktopWatchSessionId + "_" + ((int)nowLoc.DayOfWeek) + "_" + nowLoc.Hour)
                            : "";
                        RecordWatchEvent(
                            _currentItem.Id,
                            deltaMs,
                            activeProf != null ? activeProf.id : "main",
                            activeProf != null ? activeProf.name : "Main",
                            nowLoc.Hour,
                            (int)nowLoc.DayOfWeek,
                            deskEvtId,
                            null,
                            _currentItem.Title,
                            _currentItem.MediaType
                        );
                    }
                }
                _lastDesktopWatchSampleUtcMs = (ps == 3) ? nowUtcMs : 0;
                SaveState();
            }
        }

        private void ToggleFavoriteItem(string itemId)
        {
            lock (_syncLock)
            {
                ItemProgress prog;
                if (!_state.Progress.TryGetValue(itemId, out prog) || prog == null)
                {
                    prog = new ItemProgress();
                    _state.Progress[itemId] = prog;
                }
                prog.IsFavorite = !prog.IsFavorite;
                SaveState();
            }
        }

        private void ToggleWatchedItem(string itemId)
        {
            lock (_syncLock)
            {
                ItemProgress prog;
                if (!_state.Progress.TryGetValue(itemId, out prog) || prog == null)
                {
                    prog = new ItemProgress();
                    _state.Progress[itemId] = prog;
                }
                if (prog.WatchStatus == "WATCHED")
                {
                    prog.WatchStatus = "UNWATCHED";
                }
                else
                {
                    prog.WatchStatus = "WATCHED";
                    prog.PlayCount++;
                }
                SaveState();
            }
        }

        private void UpdateTheaterActionBadges()
        {
            if (_currentItem == null) return;
            bool isFav = false;
            bool isWatched = false;
            lock (_syncLock)
            {
                ItemProgress prog;
                if (_state.Progress.TryGetValue(_currentItem.Id, out prog) && prog != null)
                {
                    isFav = prog.IsFavorite;
                    isWatched = prog.WatchStatus == "WATCHED";
                }
            }
            _btnTheaterFav.BackColor = isFav ? Color.FromArgb(62, 50, 16) : _surfaceAlt;
            _btnTheaterFav.ForeColor = isFav ? Color.Gold : _textPrimary;
            _btnTheaterWatched.BackColor = isWatched ? Color.FromArgb(16, 58, 42) : _surfaceAlt;
            _btnTheaterWatched.ForeColor = isWatched ? _green : _textPrimary;
        }

        private void ShowQrLoginDialog()
        {
            Form dlg = new Form();
            dlg.Text = "Easy Wi-Fi & Tailscale Android Login";
            dlg.Size = new Size(390, 524);
            dlg.FormBorderStyle = FormBorderStyle.FixedDialog;
            dlg.MaximizeBox = false;
            dlg.MinimizeBox = false;
            dlg.StartPosition = FormStartPosition.CenterParent;
            dlg.BackColor = _bg;
            dlg.ForeColor = _textPrimary;
            if (_appIcon != null) try { dlg.Icon = _appIcon; } catch { }

            RoundedPanel card = new RoundedPanel();
            card.Size = new Size(346, 464);
            card.Location = new Point(14, 12);
            card.BackColor = _surface;
            card.CornerRadius = 20;
            card.BorderColor = _border;
            card.TopAccentHeight = 0;

            PictureBox pic = new PictureBox();
            pic.Size = new Size(216, 216);
            pic.Location = new Point(65, 16);
            pic.SizeMode = PictureBoxSizeMode.Zoom;
            pic.BackColor = Color.White;

            Label lblCode = new Label();
            lblCode.Font = new Font("Consolas", 21f, FontStyle.Bold);
            lblCode.ForeColor = _green;
            lblCode.BackColor = Color.Transparent;
            lblCode.TextAlign = ContentAlignment.MiddleCenter;
            lblCode.Location = new Point(16, 240);
            lblCode.Size = new Size(314, 36);

            Label lblRoutes = new Label();
            lblRoutes.Font = new Font("Consolas", 8.5f, FontStyle.Bold);
            lblRoutes.ForeColor = _cyan;
            lblRoutes.BackColor = Color.Transparent;
            lblRoutes.TextAlign = ContentAlignment.MiddleCenter;
            lblRoutes.Location = new Point(12, 278);
            lblRoutes.Size = new Size(322, 42);

            Label lblInfo = new Label();
            lblInfo.Text = "Scan this QR code or enter the 6-digit code\nin LootStream Android on Wi-Fi or Tailscale.";
            lblInfo.Font = new Font("Segoe UI", 9.2f);
            lblInfo.ForeColor = _textSecondary;
            lblInfo.BackColor = Color.Transparent;
            lblInfo.TextAlign = ContentAlignment.MiddleCenter;
            lblInfo.Location = new Point(16, 326);
            lblInfo.Size = new Size(314, 42);

            CyberPillButton btnNew = CreatePillButton("Generate New Code", _green, _bg, 184, 36, 18, _cyan);
            btnNew.GradientStartColor = _green;
            btnNew.GradientEndColor = _cyan;
            btnNew.Location = new Point(81, 386);

            Action renderDialog = delegate
            {
                if (pic.Image != null) pic.Image.Dispose();
                pic.Image = QrEncoder.RenderBitmap(GetQuickPairUri(), 6);
                lblCode.Text = FormatSixDigitCode(_quickCode);
                bool tsOn;
                string tsIp;
                lock (_syncLock)
                {
                    tsOn = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
                    tsIp = _tailscaleIpv4 ?? "";
                }
                string routeText = "LAN: " + GetLanUrl();
                if (tsOn && !string.IsNullOrEmpty(tsIp))
                {
                    routeText += "\nTailscale: " + tsIp + " (Port " + _state.Port + ")";
                }
                lblRoutes.Text = routeText;
            };
            renderDialog();
            btnNew.Click += delegate
            {
                RefreshQuickCode();
                renderDialog();
            };

            dlg.FormClosed += delegate
            {
                if (pic.Image != null) pic.Image.Dispose();
            };

            card.Controls.Add(pic);
            card.Controls.Add(lblCode);
            card.Controls.Add(lblRoutes);
            card.Controls.Add(lblInfo);
            card.Controls.Add(btnNew);
            dlg.Controls.Add(card);
            dlg.ShowDialog(this);
        }

        private static Label MakeLabel(string text, int x, int y, Color color)
        {
            Label lbl = new Label();
            lbl.Text = text;
            lbl.Location = new Point(x, y);
            lbl.ForeColor = color;
            lbl.AutoSize = true;
            return lbl;
        }

        private static TextBox MakeTextBox(string text, int x, int y, int width, Color back, Color fore)
        {
            TextBox tb = new TextBox();
            tb.Text = text;
            tb.Location = new Point(x, y);
            tb.Width = width;
            tb.BackColor = back;
            tb.ForeColor = fore;
            tb.BorderStyle = BorderStyle.FixedSingle;
            return tb;
        }

        private void RefreshFolderList()
        {
            if (_lstFolders == null) return;
            _lstFolders.Items.Clear();
            foreach (string folder in _state.Folders)
            {
                _lstFolders.Items.Add(folder);
            }
        }

        private void RefreshPairedDevicesList()
        {
            if (_lstPairedDevices == null) return;
            _lstPairedDevices.Items.Clear();
            lock (_syncLock)
            {
                if (_state.PairedDevices.Count == 0)
                {
                    _lstPairedDevices.Items.Add("No Android devices paired yet.");
                }
                else
                {
                    foreach (PairedDeviceInfo d in _state.PairedDevices)
                    {
                        _lstPairedDevices.Items.Add(d.deviceName);
                    }
                }
            }
        }

        private string PickFolderDialogUiThread()
        {
            string chosen = null;
            Action showAction = delegate
            {
                using (FolderBrowserDialog dlg = new FolderBrowserDialog())
                {
                    dlg.Description = "Select a folder containing movies, TV shows, videos, or music";
                    if (dlg.ShowDialog() == DialogResult.OK && !string.IsNullOrEmpty(dlg.SelectedPath))
                    {
                        chosen = dlg.SelectedPath;
                    }
                }
            };
            if (this.InvokeRequired) this.Invoke(showAction);
            else showAction();
            return chosen;
        }

        private void AddFolder()
        {
            string picked = PickFolderDialogUiThread();
            if (!string.IsNullOrEmpty(picked))
            {
                AddFolderPath(picked);
            }
        }

        private bool AddFolderPath(string path)
        {
            if (string.IsNullOrEmpty(path) || !Directory.Exists(path)) return false;
            string full = Path.GetFullPath(path.Trim());
            lock (_syncLock)
            {
                if (!_state.Folders.Contains(full)) _state.Folders.Add(full);
                SaveState();
            }
            RunOnUi(delegate { RefreshFolderList(); });
            RescanLibrary();
            AppendLog("Added media folder: " + full);
            return true;
        }

        private void RemoveFolderPath(string path)
        {
            if (string.IsNullOrEmpty(path)) return;
            lock (_syncLock)
            {
                _state.Folders.Remove(path);
                SaveState();
            }
            RunOnUi(delegate { RefreshFolderList(); });
            RescanLibrary();
            AppendLog("Removed media folder: " + path);
        }

        private void RemoveSelectedFolder()
        {
            if (_lstFolders.SelectedIndex >= 0)
            {
                RemoveFolderPath(_lstFolders.SelectedItem.ToString());
            }
        }

        private void RunOnUi(Action action)
        {
            if (this.IsDisposed) return;
            try
            {
                if (this.IsHandleCreated && this.InvokeRequired) this.BeginInvoke(action);
                else if (!this.InvokeRequired) action();
            }
            catch { }
        }

        private void ToggleServer()
        {
            if (_isRunning) StopServer();
            else StartServer();
        }

        private void StartServer()
        {
            if (_isRunning) return;

            int parsedPort;
            if (!int.TryParse(_txtPort.Text.Trim(), out parsedPort) || parsedPort < 1024 || parsedPort > 65535)
            {
                parsedPort = 8765;
                _txtPort.Text = "8765";
            }

            lock (_syncLock)
            {
                _state.ServerName = string.IsNullOrEmpty(_txtServerName.Text.Trim())
                    ? Environment.MachineName + " LootStream"
                    : _txtServerName.Text.Trim();
                _state.Port = parsedPort;
                string typedPin = _txtPin.Text.Trim();
                if (!string.IsNullOrEmpty(typedPin))
                {
                    _state.Pin = typedPin;
                    _txtPin.Text = "";
                }
                SaveState();
            }

            try
            {
                bool wantHttps = _state.UseHttps;
                bool startedHttps = false;
                bool boundWildcard = false;
                List<string> boundIps = GetAllLocalIpv4Addresses();
                if (wantHttps)
                {
                    try
                    {
                        _listener = new HttpListener();
                        _listener.IgnoreWriteExceptions = true;
                        _listener.Prefixes.Add(string.Format("https://+:{0}/", parsedPort));
                        _listener.Start();
                        startedHttps = true;
                        boundWildcard = true;
                    }
                    catch
                    {
                        try
                        {
                            _listener = new HttpListener();
                            _listener.IgnoreWriteExceptions = true;
                            _listener.Prefixes.Add(string.Format("https://localhost:{0}/", parsedPort));
                            _listener.Prefixes.Add(string.Format("https://127.0.0.1:{0}/", parsedPort));
                            foreach (string ip in boundIps)
                            {
                                try { _listener.Prefixes.Add(string.Format("https://{0}:{1}/", ip, parsedPort)); } catch { }
                            }
                            string tsBindHttps = _tailscaleIpv4;
                            if (!string.IsNullOrEmpty(tsBindHttps))
                            {
                                try { _listener.Prefixes.Add(string.Format("https://{0}:{1}/", tsBindHttps, parsedPort)); } catch { }
                            }
                            _listener.Start();
                            startedHttps = true;
                            boundWildcard = false;
                        }
                        catch (Exception tlsEx)
                        {
                            AppendLog("HTTPS bind failed (" + tlsEx.Message + ") - falling back to HTTP. Use Settings -> Generate Self-Signed Cert (UAC) to bind HTTPS.");
                            startedHttps = false;
                        }
                    }
                }

                _httpsActive = startedHttps;
                if (!startedHttps)
                {
                    _listener = new HttpListener();
                    _listener.IgnoreWriteExceptions = true;
                    try
                    {
                        _listener.Prefixes.Add(string.Format("http://+:{0}/", parsedPort));
                        _listener.Start();
                        boundWildcard = true;
                    }
                    catch
                    {
                        _listener = new HttpListener();
                        _listener.IgnoreWriteExceptions = true;
                        _listener.Prefixes.Add(string.Format("http://localhost:{0}/", parsedPort));
                        _listener.Prefixes.Add(string.Format("http://127.0.0.1:{0}/", parsedPort));
                        foreach (string ip in boundIps)
                        {
                            try { _listener.Prefixes.Add(string.Format("http://{0}:{1}/", ip, parsedPort)); } catch { }
                        }
                        string tsBindHttp = _tailscaleIpv4;
                        if (!string.IsNullOrEmpty(tsBindHttp))
                        {
                            try { _listener.Prefixes.Add(string.Format("http://{0}:{1}/", tsBindHttp, parsedPort)); } catch { }
                        }
                        _listener.Start();
                        boundWildcard = false;
                    }
                }

                _listenerBoundWildcard = boundWildcard;
                _lastBoundLocalIpsCsv = string.Join(",", boundIps.ToArray());
                _isRunning = true;
                _listenerThread = new Thread(ListenLoop);
                _listenerThread.IsBackground = true;
                _listenerThread.Start();
                StartUdpDiscoveryResponder();

                string lanUrl = GetLanUrl();
                if (_lblServerStatusPill != null)
                {
                    _lblServerStatusPill.Text = "ONLINE";
                    _lblServerStatusPill.ForeColor = _green;
                }
                if (_btnToggleServer != null)
                {
                    _btnToggleServer.Text = "Stop";
                    _btnToggleServer.BackColor = Color.FromArgb(239, 68, 68);
                    _btnToggleServer.ForeColor = Color.White;
                }
                if (_lblLanUrl != null) _lblLanUrl.Text = "LAN: " + lanUrl;
                UpdateQrAndAddressLabels();
                _btnLanStatus.Text = "ONLINE  " + lanUrl;
                _btnLanStatus.BackColor = Color.FromArgb(16, 44, 40);
                _btnLanStatus.ForeColor = _green;
                if (_lblHomeLanUrl != null) _lblHomeLanUrl.Text = lanUrl;
                RefreshSettingsUi();
                AppendLog("Server started on " + lanUrl + " (" + _catalog.Count + " media items)");
            }
            catch (Exception ex)
            {
                _isRunning = false;
                _httpsActive = false;
                if (_lblServerStatusPill != null)
                {
                    _lblServerStatusPill.Text = "ERROR";
                    _lblServerStatusPill.ForeColor = Color.FromArgb(248, 113, 113);
                }
                _btnLanStatus.Text = "SERVER ERROR";
                _btnLanStatus.ForeColor = Color.FromArgb(248, 113, 113);
                RefreshSettingsUi();
                AppendLog("Failed to start server: " + ex.Message);
            }
        }

        private void StartUdpDiscoveryResponder()
        {
            try
            {
                _udpDiscovery = new UdpClient();
                _udpDiscovery.ExclusiveAddressUse = false;
                _udpDiscovery.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
                _udpDiscovery.Client.Bind(new IPEndPoint(IPAddress.Any, 8766));
                _udpDiscovery.EnableBroadcast = true;
                IPAddress mcastGroup = IPAddress.Parse("239.255.87.66");
                try
                {
                    _udpDiscovery.JoinMulticastGroup(mcastGroup);
                }
                catch { }
                foreach (string lanIp in GetAllLocalIpv4Addresses())
                {
                    try
                    {
                        IPAddress localAddr;
                        if (IPAddress.TryParse(lanIp, out localAddr))
                        {
                            _udpDiscovery.Client.SetSocketOption(
                                SocketOptionLevel.IP,
                                SocketOptionName.AddMembership,
                                new MulticastOption(mcastGroup, localAddr)
                            );
                        }
                    }
                    catch { }
                }

                _udpThread = new Thread((ThreadStart)delegate
                {
                    while (_isRunning && _udpDiscovery != null)
                    {
                        try
                        {
                            IPEndPoint remote = new IPEndPoint(IPAddress.Any, 0);
                            byte[] data = _udpDiscovery.Receive(ref remote);
                            string msg = Encoding.UTF8.GetString(data).Trim();
                            if (!msg.StartsWith("LOOTSTREAM_DISCOVER", StringComparison.Ordinal)) continue;
                            if (_state.UdpDiscoveryEnabled.HasValue && !_state.UdpDiscoveryEnabled.Value) continue;

                            string scheme = GetActiveScheme();
                            List<string> urls = new List<string>();
                            foreach (string ip in GetAllLocalIpv4Addresses())
                            {
                                urls.Add(string.Format("{0}://{1}:{2}", scheme, ip, _state.Port));
                            }
                            if (urls.Count == 0) urls.Add(string.Format("{0}://127.0.0.1:{1}", scheme, _state.Port));

                            Dictionary<string, object> resp = new Dictionary<string, object>();
                            string tsIpSnap;
                            lock (_syncLock)
                            {
                                tsIpSnap = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value)
                                    ? (_tailscaleIpv4 ?? "")
                                    : "";
                                resp["service"] = "lootstream-host";
                                resp["serverId"] = _state.ServerId;
                                resp["serverName"] = _state.ServerName;
                                resp["hostPlatform"] = "Windows";
                                resp["port"] = _state.Port;
                                resp["https"] = _httpsActive;
                                resp["useHttps"] = _httpsActive;
                                resp["urls"] = urls;
                                resp["requiresPin"] = !string.IsNullOrEmpty(_state.Pin);
                                resp["quickCodeActive"] = true;
                                if (!string.IsNullOrEmpty(tsIpSnap))
                                {
                                    resp["tailscaleIp"] = tsIpSnap;
                                    resp["tailscaleUrl"] = string.Format("{0}://{1}:{2}", scheme, tsIpSnap, _state.Port);
                                }
                            }
                            byte[] bytes = Encoding.UTF8.GetBytes(_json.Serialize(resp));
                            _udpDiscovery.Send(bytes, bytes.Length, remote);
                        }
                        catch (ObjectDisposedException)
                        {
                            break;
                        }
                        catch
                        {
                            if (!_isRunning) break;
                        }
                    }
                });
                _udpThread.IsBackground = true;
                _udpThread.Start();
            }
            catch { }
        }

        private void StopServer()
        {
            _isRunning = false;
            _httpsActive = false;
            try
            {
                if (_udpDiscovery != null)
                {
                    _udpDiscovery.Close();
                    _udpDiscovery = null;
                }
            }
            catch { }
            try
            {
                if (_listener != null)
                {
                    _listener.Stop();
                    _listener.Close();
                    _listener = null;
                }
            }
            catch { }

            RunOnUi(delegate
            {
                if (_lblServerStatusPill != null)
                {
                    _lblServerStatusPill.Text = "STOPPED";
                    _lblServerStatusPill.ForeColor = _textSecondary;
                }
                if (_btnLanStatus != null)
                {
                    _btnLanStatus.Text = "SERVER STOPPED";
                    _btnLanStatus.BackColor = _surfaceAlt;
                    _btnLanStatus.ForeColor = _textSecondary;
                }
                if (_btnToggleServer != null)
                {
                    _btnToggleServer.Text = "Start";
                    _btnToggleServer.BackColor = _cyan;
                    _btnToggleServer.ForeColor = _bg;
                }
            });
            AppendLog("Server stopped.");
        }

        private void ListenLoop()
        {
            while (_isRunning && _listener != null)
            {
                try
                {
                    HttpListenerContext ctx = _listener.GetContext();
                    ThreadPool.QueueUserWorkItem(delegate(object _) { HandleRequest(ctx); });
                }
                catch
                {
                    if (!_isRunning) break;
                }
            }
        }

        private void HandleRequest(HttpListenerContext ctx)
        {
            HttpListenerRequest req = ctx.Request;
            HttpListenerResponse res = ctx.Response;
            string path = req.Url.AbsolutePath;
            string method = req.HttpMethod.ToUpperInvariant();

            try
            {
                if (method == "GET" && (path == "/" || path == "/index.html"))
                {
                    ServeEmbeddedAsset(res, "index.html", "text/html; charset=utf-8");
                    return;
                }
                if (method == "GET" && path == "/styles.css")
                {
                    ServeEmbeddedAsset(res, "styles.css", "text/css; charset=utf-8");
                    return;
                }
                if (method == "GET" && path == "/app.js")
                {
                    ServeEmbeddedAsset(res, "app.js", "application/javascript; charset=utf-8");
                    return;
                }
                if (method == "GET" && path == "/d3.v7.min.js")
                {
                    ServeEmbeddedAsset(res, "d3.v7.min.js", "application/javascript; charset=utf-8");
                    return;
                }
                if (method == "GET" && path.StartsWith("/emulator/"))
                {
                    string emuRel = path.Substring("/emulator/".Length);
                    if (emuRel == "emulator.min.js") { ServeEmbeddedAsset(res, "emulator.min.js", "application/javascript; charset=utf-8"); return; }
                    if (emuRel == "emulator.min.css") { ServeEmbeddedAsset(res, "emulator.min.css", "text/css; charset=utf-8"); return; }
                    if (emuRel == "version.json") { ServeEmbeddedAsset(res, "emulator.version.json", "application/json; charset=utf-8"); return; }
                    if (emuRel == "compression/extract7z.js") { ServeEmbeddedAsset(res, "emulator.extract7z.js", "application/javascript; charset=utf-8"); return; }
                    if (emuRel == "compression/extractzip.js") { ServeEmbeddedAsset(res, "emulator.extractzip.js", "application/javascript; charset=utf-8"); return; }
                    if (emuRel == "cores/reports/fceumm.json") { ServeEmbeddedAsset(res, "emulator.fceumm.json", "application/json; charset=utf-8"); return; }
                    if (emuRel == "cores/reports/nestopia.json") { ServeEmbeddedAsset(res, "emulator.nestopia.json", "application/json; charset=utf-8"); return; }
                    if (emuRel == "cores/reports/snes9x.json") { ServeEmbeddedAsset(res, "emulator.snes9x.json", "application/json; charset=utf-8"); return; }
                    if (emuRel == "cores/fceumm-legacy-wasm.data") { ServeEmbeddedAsset(res, "emulator.fceumm-legacy-wasm.data", "application/octet-stream"); return; }
                    if (emuRel == "cores/nestopia-legacy-wasm.data") { ServeEmbeddedAsset(res, "emulator.nestopia-legacy-wasm.data", "application/octet-stream"); return; }
                    if (emuRel == "cores/snes9x-legacy-wasm.data") { ServeEmbeddedAsset(res, "emulator.snes9x-legacy-wasm.data", "application/octet-stream"); return; }
                    res.StatusCode = 404;
                    res.Close();
                    return;
                }

                if (method == "GET" && path == "/api/info")
                {
                    Dictionary<string, object> profPayload = BuildProfilesPayload();
                    Dictionary<string, object> tcPayload = GetTranscodePayload(false);
                    Dictionary<string, object> info = new Dictionary<string, object>();
                    lock (_syncLock)
                    {
                        info["serverId"] = _state.ServerId;
                        info["serverName"] = _state.ServerName;
                        info["version"] = SelfInstaller.AppVersion;
                        info["hostPlatform"] = "Windows";
                        info["requiresPin"] = !string.IsNullOrEmpty(_state.Pin);
                        info["useHttps"] = _httpsActive;
                        info["itemCount"] = _catalog.Count;
                    }
                    info["profiles"] = profPayload["profiles"];
                    info["activeProfileId"] = profPayload["activeProfileId"];
                    info["profileSetupCompleted"] = profPayload["profileSetupCompleted"];
                    info["transcode"] = tcPayload;
                    WriteJson(res, 200, info);
                    return;
                }

                if (method == "GET" && path == "/api/transcode/capabilities")
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    string refRaw = req.QueryString["refresh"] ?? "0";
                    bool doRefresh = refRaw == "1" || string.Equals(refRaw, "true", StringComparison.OrdinalIgnoreCase);
                    WriteJson(res, 200, GetTranscodePayload(doRefresh));
                    return;
                }

                if (method == "GET" && path == "/api/profiles")
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    WriteJson(res, 200, BuildProfilesPayload());
                    return;
                }

                if (method == "POST" && path == "/api/profiles")
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    string pName = payload.ContainsKey("name") && payload["name"] != null ? payload["name"].ToString() : "";
                    string pMax = payload.ContainsKey("maxRating") && payload["maxRating"] != null ? payload["maxRating"].ToString() : "NC-17";
                    string pColor = payload.ContainsKey("avatarColorHex") && payload["avatarColorHex"] != null ? payload["avatarColorHex"].ToString() : "";
                    bool pSel = !payload.ContainsKey("select") || payload["select"] == null || Convert.ToBoolean(payload["select"]);
                    bool okP;
                    Dictionary<string, object> respP;
                    CreateProfile(pName, pMax, pColor, pSel, out okP, out respP);
                    WriteJson(res, okP ? 200 : 400, respP);
                    return;
                }

                if (method == "POST" && path == "/api/profiles/select")
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    string pid = payload.ContainsKey("profileId") && payload["profileId"] != null ? payload["profileId"].ToString() : "";
                    bool okS;
                    Dictionary<string, object> respS;
                    SelectProfile(pid, out okS, out respS);
                    WriteJson(res, okS ? 200 : 404, respS);
                    return;
                }

                if (method == "POST" && path.StartsWith("/api/profiles/", StringComparison.Ordinal))
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    string restP = path.Substring("/api/profiles/".Length);
                    int slashP = restP.IndexOf('/');
                    if (slashP <= 0)
                    {
                        WriteJson(res, 404, new Dictionary<string, object> { { "error", "Invalid profile action" } });
                        return;
                    }
                    string profileIdArg = Uri.UnescapeDataString(restP.Substring(0, slashP)).Trim();
                    string profileAction = restP.Substring(slashP + 1).TrimEnd('/');
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    if (profileAction == "update")
                    {
                        string uName = (payload.ContainsKey("name") && payload["name"] != null) ? payload["name"].ToString() : null;
                        string uRate = (payload.ContainsKey("maxRating") && payload["maxRating"] != null) ? payload["maxRating"].ToString() : null;
                        string uColor = (payload.ContainsKey("avatarColorHex") && payload["avatarColorHex"] != null) ? payload["avatarColorHex"].ToString() : null;
                        bool okU;
                        Dictionary<string, object> respU;
                        UpdateProfile(profileIdArg, uName, uRate, uColor, true, out okU, out respU);
                        WriteJson(res, okU ? 200 : 400, respU);
                        return;
                    }
                    if (profileAction == "delete")
                    {
                        bool okD;
                        Dictionary<string, object> respD;
                        DeleteProfile(profileIdArg, out okD, out respD);
                        WriteJson(res, okD ? 200 : 400, respD);
                        return;
                    }
                    WriteJson(res, 404, new Dictionary<string, object> { { "error", "Unknown profile action" } });
                    return;
                }

                if (method == "POST" && path == "/api/pair")
                {
                    string body = ReadBody(req);
                    Dictionary<string, object> payload = ParseJsonObject(body);
                    string submittedPin = payload.ContainsKey("pin") && payload["pin"] != null ? payload["pin"].ToString().Trim() : "";
                    string quickCode = payload.ContainsKey("quickCode") && payload["quickCode"] != null ? payload["quickCode"].ToString().Trim() : "";
                    string deviceName = payload.ContainsKey("deviceName") && payload["deviceName"] != null ? payload["deviceName"].ToString() : "Android";

                    Dictionary<string, object> result = new Dictionary<string, object>();
                    lock (_syncLock)
                    {
                        string invalidReason = "";
                        if (!string.IsNullOrEmpty(quickCode))
                        {
                            if (!string.Equals(_quickCode, quickCode, StringComparison.Ordinal))
                            {
                                invalidReason = "Incorrect 6-digit code";
                            }
                        }
                        else if (!string.IsNullOrEmpty(_state.Pin) && !string.Equals(_state.Pin, submittedPin, StringComparison.Ordinal))
                        {
                            invalidReason = "Incorrect pairing PIN";
                        }

                        if (!string.IsNullOrEmpty(invalidReason))
                        {
                            AppendLog("Rejected pairing from " + deviceName + " (" + invalidReason + ")");
                            WriteJson(res, 401, new Dictionary<string, object> { { "error", invalidReason } });
                            return;
                        }
                        string token = Guid.NewGuid().ToString("N");
                        if (!_state.ValidTokens.Contains(token)) _state.ValidTokens.Add(token);
                        _state.PairedDevices.Add(new PairedDeviceInfo
                        {
                            deviceName = deviceName,
                            pairedAt = ToUnixMs(DateTime.UtcNow)
                        });
                        if (_state.PairedDevices.Count > 25)
                        {
                            _state.PairedDevices.RemoveRange(0, _state.PairedDevices.Count - 25);
                        }
                        SaveState();

                        result["token"] = token;
                        result["serverId"] = _state.ServerId;
                        result["serverName"] = _state.ServerName;
                        result["version"] = SelfInstaller.AppVersion;
                        result["hostPlatform"] = "Windows";
                        if (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value && !string.IsNullOrEmpty(_tailscaleIpv4))
                        {
                            result["tailscaleIp"] = _tailscaleIpv4;
                            result["remoteUrl"] = GetTailscaleUrl();
                        }
                    }
                    RunOnUi(delegate { RefreshPairedDevicesList(); });
                    AppendLog("Paired Android device: " + deviceName);
                    WriteJson(res, 200, result);
                    return;
                }

                if (method == "GET" && path == "/api/library")
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }

                    List<Dictionary<string, object>> itemsOut = BuildPublicItems();
                    Dictionary<string, object> profPayloadLib = BuildProfilesPayload();
                    string serverId;
                    string serverName;
                    lock (_syncLock)
                    {
                        serverId = _state.ServerId;
                        serverName = _state.ServerName;
                    }

                    Dictionary<string, object> libResp = new Dictionary<string, object>();
                    libResp["serverId"] = serverId;
                    libResp["serverName"] = serverName;
                    libResp["profiles"] = profPayloadLib["profiles"];
                    libResp["activeProfileId"] = profPayloadLib["activeProfileId"];
                    libResp["profileSetupCompleted"] = profPayloadLib["profileSetupCompleted"];
                    libResp["watchEvents"] = SnapshotWatchEvents();
                    libResp["items"] = itemsOut;
                    WriteJson(res, 200, libResp);
                    AppendLog("Synced library (" + itemsOut.Count + " items)");
                    return;
                }

                if (method == "GET" && path == "/api/stats")
                {
                    bool isLocalStats = IsLocalLoopback(req);
                    if (!isLocalStats && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    Dictionary<string, object> profPayloadStats = BuildProfilesPayload();
                    Dictionary<string, object> statsResp = new Dictionary<string, object>();
                    statsResp["profiles"] = profPayloadStats["profiles"];
                    statsResp["activeProfileId"] = profPayloadStats["activeProfileId"];
                    statsResp["watchEvents"] = SnapshotWatchEvents();
                    statsResp["items"] = BuildPublicItems();
                    WriteJson(res, 200, statsResp);
                    return;
                }

                if ((method == "GET" || method == "HEAD") && path.StartsWith("/api/stream/"))
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    string itemId = Uri.UnescapeDataString(path.Substring("/api/stream/".Length));
                    MediaEntry entry = null;
                    lock (_syncLock)
                    {
                        if (_catalogById.ContainsKey(itemId)) entry = _catalogById[itemId];
                    }
                    if (entry == null || !File.Exists(entry.FilePath))
                    {
                        res.StatusCode = 404;
                        res.Close();
                        return;
                    }
                    string extractParam = req.QueryString["extract"] ?? "";
                    if (string.Equals(extractParam, "rom", StringComparison.OrdinalIgnoreCase))
                    {
                        string extName;
                        string extSys;
                        byte[] romBytes = ExtractRomBytes(entry.FilePath, out extName, out extSys);
                        if (romBytes != null)
                        {
                            res.StatusCode = 200;
                            res.ContentType = "application/octet-stream";
                            res.AddHeader("Access-Control-Allow-Origin", "*");
                            res.AddHeader("Access-Control-Expose-Headers", "X-LootStream-Rom-Name, X-LootStream-Rom-System");
                            if (!string.IsNullOrEmpty(extName)) res.AddHeader("X-LootStream-Rom-Name", extName);
                            if (!string.IsNullOrEmpty(extSys)) res.AddHeader("X-LootStream-Rom-System", extSys);
                            res.ContentLength64 = romBytes.Length;
                            if (method != "HEAD")
                            {
                                res.OutputStream.Write(romBytes, 0, romBytes.Length);
                                res.OutputStream.Flush();
                            }
                            res.Close();
                            return;
                        }
                    }
                    string tcFlag = (req.QueryString["transcode"] ?? "0").Trim().ToLowerInvariant();
                    string tcModeRaw = (req.QueryString["mode"] ?? "").Trim().ToLowerInvariant();
                    bool wantTranscode = (tcFlag == "1" || tcFlag == "true" || tcFlag == "yes" ||
                        (!string.IsNullOrEmpty(tcModeRaw) && tcModeRaw != "direct" && tcModeRaw != "none" && tcModeRaw != "off"))
                        && !string.Equals(entry.MediaType, "AUDIO", StringComparison.OrdinalIgnoreCase)
                        && !string.Equals(entry.MediaType, "GAME", StringComparison.OrdinalIgnoreCase);
                    if (wantTranscode)
                    {
                        if (ServeTranscodedStream(req, res, entry, method == "HEAD"))
                        {
                            return;
                        }
                    }
                    ServeFileWithRange(req, res, entry.FilePath, method == "HEAD");
                    return;
                }

                if (method == "GET" && path.StartsWith("/api/artwork/"))
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    string itemId = Uri.UnescapeDataString(path.Substring("/api/artwork/".Length));
                    string kind = req.QueryString["kind"] ?? "poster";
                    MediaEntry entry = null;
                    lock (_syncLock)
                    {
                        if (_catalogById.ContainsKey(itemId)) entry = _catalogById[itemId];
                    }
                    if (entry == null)
                    {
                        res.StatusCode = 404;
                        res.Close();
                        return;
                    }
                    string artPath = kind == "backdrop" ? entry.BackdropPath : entry.PosterPath;
                    if (string.IsNullOrEmpty(artPath)) artPath = !string.IsNullOrEmpty(entry.PosterPath) ? entry.PosterPath : entry.BackdropPath;
                    if (string.IsNullOrEmpty(artPath) || !File.Exists(artPath))
                    {
                        res.StatusCode = 404;
                        res.Close();
                        return;
                    }
                    byte[] artBytes = File.ReadAllBytes(artPath);
                    res.StatusCode = 200;
                    res.ContentType = GetMimeType(Path.GetExtension(artPath));
                    res.ContentLength64 = artBytes.Length;
                    res.OutputStream.Write(artBytes, 0, artBytes.Length);
                    res.OutputStream.Flush();
                    res.Close();
                    return;
                }

                if (method == "GET" && path.StartsWith("/api/items/") && path.EndsWith("/subtitles"))
                {
                    if (!IsLocalLoopback(req) && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    string rawSubId = path.Substring("/api/items/".Length);
                    rawSubId = rawSubId.Substring(0, rawSubId.Length - "/subtitles".Length).Trim('/');
                    string itemId = Uri.UnescapeDataString(rawSubId);
                    string fmt = (req.QueryString["format"] ?? "vtt").Trim();
                    bool asJson = (req.QueryString["json"] ?? "0") == "1";
                    string subContent;
                    string subMime;
                    string subLabel;
                    if (!GetItemSubtitles(itemId, fmt, out subContent, out subMime, out subLabel))
                    {
                        if (asJson)
                        {
                            WriteJson(res, 200, new Dictionary<string, object> { { "exists", false }, { "content", "" }, { "label", "" } });
                        }
                        else
                        {
                            res.StatusCode = 404;
                            res.AddHeader("Access-Control-Allow-Origin", "*");
                            res.Close();
                        }
                        return;
                    }
                    if (asJson)
                    {
                        WriteJson(res, 200, new Dictionary<string, object> { { "exists", true }, { "content", subContent }, { "label", subLabel } });
                        return;
                    }
                    byte[] subBytes = Encoding.UTF8.GetBytes(subContent);
                    res.StatusCode = 200;
                    res.ContentType = subMime;
                    res.AddHeader("Access-Control-Allow-Origin", "*");
                    res.AddHeader("Cache-Control", "no-cache");
                    res.ContentLength64 = subBytes.Length;
                    res.OutputStream.Write(subBytes, 0, subBytes.Length);
                    res.OutputStream.Flush();
                    res.Close();
                    return;
                }

                if (method == "POST" && path.StartsWith("/api/items/"))
                {
                    bool isLocal = IsLocalLoopback(req);
                    if (!isLocal && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    string rest = path.Substring("/api/items/".Length);
                    int slash = rest.IndexOf('/');
                    if (slash <= 0)
                    {
                        res.StatusCode = 404;
                        res.Close();
                        return;
                    }
                    string itemId = Uri.UnescapeDataString(rest.Substring(0, slash));
                    string action = rest.Substring(slash + 1).TrimEnd('/');
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));

                    if (action == "subtitles/generate")
                    {
                        Dictionary<string, object> genRes = GenerateItemSubtitles(itemId);
                        WriteJson(res, 200, genRes);
                        return;
                    }
                    if (action == "subtitles/save")
                    {
                        string content = payload.ContainsKey("content") && payload["content"] != null ? payload["content"].ToString() : "";
                        string fmt = payload.ContainsKey("format") && payload["format"] != null ? payload["format"].ToString() : "auto";
                        string lbl = payload.ContainsKey("label") && payload["label"] != null ? payload["label"].ToString() : "";
                        Dictionary<string, object> saveSubRes = SaveItemSubtitles(itemId, content, fmt, lbl);
                        bool okSub = saveSubRes.ContainsKey("ok") && Convert.ToBoolean(saveSubRes["ok"]);
                        WriteJson(res, okSub ? 200 : 400, saveSubRes);
                        return;
                    }
                    if (action == "subtitles/delete")
                    {
                        WriteJson(res, 200, DeleteItemSubtitles(itemId));
                        return;
                    }

                    lock (_syncLock)
                    {
                        ItemProgress prog;
                        if (!_state.Progress.TryGetValue(itemId, out prog))
                        {
                            prog = new ItemProgress();
                            _state.Progress[itemId] = prog;
                        }
                        if (action == "progress")
                        {
                            if (payload.ContainsKey("positionMs")) prog.PlaybackPositionMs = Convert.ToInt64(payload["positionMs"]);
                            if (payload.ContainsKey("durationMs")) prog.DurationMs = Convert.ToInt64(payload["durationMs"]);
                            if (payload.ContainsKey("watchStatus") && payload["watchStatus"] != null) prog.WatchStatus = payload["watchStatus"].ToString();
                            prog.LastPlayedAt = ToUnixMs(DateTime.UtcNow);

                            long deltaMs = 0;
                            if (payload.ContainsKey("watchedDeltaMs") && payload["watchedDeltaMs"] != null)
                            {
                                try { deltaMs = Convert.ToInt64(payload["watchedDeltaMs"]); } catch { deltaMs = 0; }
                            }
                            if (deltaMs > 0)
                            {
                                string reqPid = payload.ContainsKey("profileId") && payload["profileId"] != null ? payload["profileId"].ToString() : "";
                                string reqPname = payload.ContainsKey("profileName") && payload["profileName"] != null ? payload["profileName"].ToString() : "";
                                string reqCid = payload.ContainsKey("clientEventId") && payload["clientEventId"] != null ? payload["clientEventId"].ToString() : "";
                                string reqTitle = payload.ContainsKey("title") && payload["title"] != null ? payload["title"].ToString() : "";
                                string reqMtype = payload.ContainsKey("mediaType") && payload["mediaType"] != null ? payload["mediaType"].ToString() : "";
                                int reqHr = -1;
                                if (payload.ContainsKey("hourOfDay") && payload["hourOfDay"] != null)
                                {
                                    try { reqHr = Convert.ToInt32(payload["hourOfDay"]); } catch { reqHr = -1; }
                                }
                                int reqDow = -1;
                                if (payload.ContainsKey("dayOfWeek") && payload["dayOfWeek"] != null)
                                {
                                    try { reqDow = Convert.ToInt32(payload["dayOfWeek"]); } catch { reqDow = -1; }
                                }
                                List<string> reqGenres = new List<string>();
                                if (payload.ContainsKey("genres") && payload["genres"] != null)
                                {
                                    System.Collections.IEnumerable genreEnum = payload["genres"] as System.Collections.IEnumerable;
                                    if (genreEnum != null && !(payload["genres"] is string))
                                    {
                                        foreach (object gObj in genreEnum)
                                        {
                                            if (gObj != null) reqGenres.Add(gObj.ToString());
                                        }
                                    }
                                }
                                RecordWatchEvent(itemId, deltaMs, reqPid, reqPname, reqHr, reqDow, reqCid, reqGenres, reqTitle, reqMtype);
                            }
                        }
                        else if (action == "favorite")
                        {
                            if (payload.ContainsKey("isFavorite")) prog.IsFavorite = Convert.ToBoolean(payload["isFavorite"]);
                        }
                        else if (action == "watched")
                        {
                            if (payload.ContainsKey("watchStatus") && payload["watchStatus"] != null) prog.WatchStatus = payload["watchStatus"].ToString();
                            if (prog.WatchStatus == "WATCHED") prog.PlayCount++;
                        }
                        SaveState();
                    }
                    WriteJson(res, 200, new Dictionary<string, object> { { "ok", true } });
                    return;
                }

                if (path.StartsWith("/api/games/") && (path.EndsWith("/saves") || path.EndsWith("/autosave")))
                {
                    bool isLocal = IsLocalLoopback(req);
                    if (!isLocal && !IsAuthorized(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    bool isBundle = path.EndsWith("/saves");
                    string suffix = isBundle ? "/saves" : "/autosave";
                    string trimmed = path.Substring("/api/games/".Length);
                    trimmed = trimmed.Substring(0, trimmed.Length - suffix.Length).Trim('/');
                    string itemId = Uri.UnescapeDataString(trimmed);
                    string syncKey = (req.QueryString["syncKey"] ?? "").Trim();
                    if (string.IsNullOrEmpty(itemId))
                    {
                        WriteJson(res, 400, new Dictionary<string, object> { { "ok", false }, { "error", "Missing game itemId" } });
                        return;
                    }
                    if (method == "GET")
                    {
                        WriteJson(res, 200, isBundle ? LoadGameSavesBundle(itemId, syncKey) : LoadGameAutoSave(itemId, syncKey));
                        return;
                    }
                    if (method == "POST")
                    {
                        Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                        Dictionary<string, object> saveResult = SaveGameSavesBundle(itemId, payload);
                        bool okSave = saveResult.ContainsKey("ok") && Convert.ToBoolean(saveResult["ok"]);
                        WriteJson(res, okSave ? 200 : 400, saveResult);
                        return;
                    }
                }

                if (method == "GET" && path == "/api/metadata/lookup")
                {
                    bool isLocal = req.RemoteEndPoint != null && IPAddress.IsLoopback(req.RemoteEndPoint.Address);
                    if (!isLocal && !IsValidToken(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    string lookupTitle = (req.QueryString["title"] ?? "").Trim();
                    string yearRaw = (req.QueryString["year"] ?? "").Trim();
                    int? yearVal = null;
                    int parsedYr;
                    if (int.TryParse(yearRaw, out parsedYr)) yearVal = parsedYr;
                    string mtype = (req.QueryString["type"] ?? "movie").Trim();
                    string tmdbIdParam = (req.QueryString["tmdbId"] ?? "").Trim();
                    string imdbIdParam = (req.QueryString["imdbId"] ?? "").Trim();
                    string seasonRaw = (req.QueryString["season"] ?? "").Trim();
                    string episodeRaw = (req.QueryString["episode"] ?? "").Trim();
                    int? seasonVal = null;
                    int? episodeVal = null;
                    int parsedSn;
                    int parsedEp;
                    if (int.TryParse(seasonRaw, out parsedSn)) seasonVal = parsedSn;
                    if (int.TryParse(episodeRaw, out parsedEp)) episodeVal = parsedEp;
                    bool dataSaver = (req.QueryString["dataSaver"] ?? "0") == "1";

                    bool providerConfigured;
                    Dictionary<string, object> metaObj = LookupPrivateMetadata(
                        lookupTitle,
                        yearVal,
                        mtype,
                        dataSaver,
                        out providerConfigured,
                        tmdbIdParam,
                        imdbIdParam,
                        seasonVal,
                        episodeVal
                    );
                    WriteJson(res, 200, new Dictionary<string, object>
                    {
                        { "providerConfigured", providerConfigured },
                        { "matched", metaObj != null },
                        { "metadata", metaObj }
                    });
                    return;
                }

                if (method == "GET" && path == "/api/metadata/search")
                {
                    bool isLocalSearch = req.RemoteEndPoint != null && IPAddress.IsLoopback(req.RemoteEndPoint.Address);
                    if (!isLocalSearch && !IsValidToken(req))
                    {
                        WriteJson(res, 401, new Dictionary<string, object> { { "error", "Unauthorized" } });
                        return;
                    }
                    string sTitle = (req.QueryString["title"] ?? "").Trim();
                    string sYearRaw = (req.QueryString["year"] ?? "").Trim();
                    int? sYearVal = null;
                    int sParsedYr;
                    if (int.TryParse(sYearRaw, out sParsedYr)) sYearVal = sParsedYr;
                    string sType = (req.QueryString["type"] ?? "movie").Trim();
                    string sImdbId = (req.QueryString["imdbId"] ?? "").Trim();
                    string sTmdbId = (req.QueryString["tmdbId"] ?? "").Trim();

                    bool sConfigured;
                    List<Dictionary<string, object>> candidates = SearchPrivateMetadataCandidates(
                        sTitle, sYearVal, sType, sImdbId, sTmdbId, out sConfigured
                    );
                    WriteJson(res, 200, new Dictionary<string, object>
                    {
                        { "providerConfigured", sConfigured },
                        { "candidates", candidates }
                    });
                    return;
                }

                if (path.StartsWith("/api/host/", StringComparison.Ordinal))
                {
                    bool isLocalHostMgmt = req.RemoteEndPoint != null && IPAddress.IsLoopback(req.RemoteEndPoint.Address);
                    if (!isLocalHostMgmt)
                    {
                        WriteJson(res, 403, new Dictionary<string, object> { { "error", "Host management is restricted to localhost" } });
                        return;
                    }
                }

                if (method == "GET" && path == "/api/host/state")
                {
                    List<Dictionary<string, object>> items = BuildPublicItems();
                    Dictionary<string, object> profPayloadHost = BuildProfilesPayload();
                    string scheme = GetActiveScheme();
                    List<string> lanUrls = new List<string>();
                    foreach (string ip in GetAllLocalIpv4Addresses())
                    {
                        lanUrls.Add(string.Format("{0}://{1}:{2}", scheme, ip, _state.Port));
                    }
                    if (lanUrls.Count == 0) lanUrls.Add(string.Format("{0}://127.0.0.1:{1}", scheme, _state.Port));

                    Dictionary<string, object> stateResp = new Dictionary<string, object>();
                    string pairUri = GetQuickPairUri();
                    bool hasTmdbKey;
                    bool hasOmdbKey;
                    GetMetadataProviderStatus(out hasTmdbKey, out hasOmdbKey);
                    bool providersConfigured = true;
                    Dictionary<string, object> updSnapshot = GetUpdateStatusDict();
                    Dictionary<string, object> tcHostPayload = GetTranscodePayload(false);
                    bool hasFfprobe = !string.IsNullOrEmpty(FindWindowsExe("ffprobe.exe"));
                    lock (_syncLock)
                    {
                        stateResp["serverId"] = _state.ServerId;
                        stateResp["serverName"] = _state.ServerName;
                        stateResp["version"] = SelfInstaller.AppVersion;
                        stateResp["hostPlatform"] = "Windows";
                        stateResp["port"] = _state.Port;
                        stateResp["scheme"] = scheme;
                        stateResp["useHttps"] = _state.UseHttps;
                        stateResp["httpsActive"] = _httpsActive;
                        stateResp["httpsCertPath"] = _state.HttpsCertThumbprint ?? "";
                        stateResp["httpsKeyPath"] = "";
                        stateResp["udpDiscoveryEnabled"] = (!_state.UdpDiscoveryEnabled.HasValue || _state.UdpDiscoveryEnabled.Value);
                        stateResp["autoWebFallback"] = (!_state.AutoWebFallbackOnDecodeFail.HasValue || _state.AutoWebFallbackOnDecodeFail.Value);
                        stateResp["preferWebPlayer"] = (_state.PreferWebTheaterPlayer.HasValue && _state.PreferWebTheaterPlayer.Value);
                        stateResp["retroarchPath"] = _state.RetroArchPath ?? "";
                        stateResp["retroarchCoresDir"] = _state.RetroArchCoresDir ?? "";
                        stateResp["preferNativeRetroArch"] = (_state.PreferNativeRetroArch.HasValue && _state.PreferNativeRetroArch.Value);
                        stateResp["requiresPin"] = !string.IsNullOrEmpty(_state.Pin);
                        stateResp["metadataProvidersConfigured"] = providersConfigured;
                        stateResp["imdbEnabled"] = true;
                        stateResp["tmdbConfigured"] = hasTmdbKey;
                        stateResp["omdbConfigured"] = hasOmdbKey;
                        stateResp["quickCode"] = _quickCode;
                        stateResp["quickPairUri"] = pairUri;
                        stateResp["lanUrls"] = lanUrls;
                        stateResp["remoteAccessTailscaleEnabled"] = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
                        stateResp["tailscaleIp"] = _tailscaleIpv4 ?? "";
                        stateResp["tailscaleUrl"] = GetTailscaleUrl();
                        stateResp["tailscaleInstalled"] = _tailscaleInstalled;
                        stateResp["tailscaleLoggedIn"] = _tailscaleLoggedIn;
                        stateResp["tailscaleStatus"] = _tailscaleStatusMessage ?? "";
                        stateResp["folders"] = new List<string>(_state.Folders);
                        stateResp["pairedDevices"] = new List<PairedDeviceInfo>(_state.PairedDevices);
                        stateResp["activityLog"] = new List<string>(_activityLog);
                        stateResp["ffprobeAvailable"] = hasFfprobe;
                        stateResp["transcode"] = tcHostPayload;
                        stateResp["updateInfo"] = updSnapshot;
                        stateResp["profiles"] = profPayloadHost["profiles"];
                        stateResp["activeProfileId"] = profPayloadHost["activeProfileId"];
                        stateResp["profileSetupCompleted"] = profPayloadHost["profileSetupCompleted"];
                        stateResp["watchEvents"] = SnapshotWatchEvents();
                        stateResp["items"] = items;
                    }
                    WriteJson(res, 200, stateResp);
                    return;
                }

                if (method == "GET" && path == "/api/retroarch/cores")
                {
                    if (!IsLocalLoopback(req))
                    {
                        WriteJson(res, 403, new Dictionary<string, object> { { "error", "RetroArch native inspection is restricted to localhost" } });
                        return;
                    }
                    WriteJson(res, 200, DiscoverRetroArchSetup());
                    return;
                }

                if (method == "GET" && path == "/api/host/updates")
                {
                    WriteJson(res, 200, GetUpdateStatusDict());
                    return;
                }

                if (method == "GET" && path == "/api/host/browse-dirs")
                {
                    string rawDir = req.QueryString["path"];
                    string userHome = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
                    string target = string.IsNullOrEmpty(rawDir) ? userHome : rawDir;
                    List<Dictionary<string, string>> dirs = new List<Dictionary<string, string>>();
                    string parentPath = null;

                    if (string.Equals(target, "__DRIVES__", StringComparison.Ordinal))
                    {
                        foreach (DriveInfo d in DriveInfo.GetDrives())
                        {
                            if (d.IsReady)
                            {
                                dirs.Add(new Dictionary<string, string> { { "name", d.Name }, { "path", d.Name } });
                            }
                        }
                    }
                    else
                    {
                        if (!Directory.Exists(target)) target = userHome;
                        try
                        {
                            string[] subdirs = Directory.GetDirectories(target);
                            Array.Sort(subdirs, StringComparer.OrdinalIgnoreCase);
                            foreach (string sd in subdirs)
                            {
                                DirectoryInfo di = new DirectoryInfo(sd);
                                if ((di.Attributes & FileAttributes.Hidden) != 0) continue;
                                dirs.Add(new Dictionary<string, string> { { "name", di.Name }, { "path", di.FullName } });
                                if (dirs.Count >= 150) break;
                            }
                        }
                        catch { }
                        DirectoryInfo parent = Directory.GetParent(target);
                        parentPath = parent != null ? parent.FullName : "__DRIVES__";
                    }

                    WriteJson(res, 200, new Dictionary<string, object>
                    {
                        { "currentPath", target },
                        { "parentPath", parentPath },
                        { "directories", dirs }
                    });
                    return;
                }

                if (method == "POST" && path == "/api/host/folders")
                {
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    string folder = payload.ContainsKey("path") && payload["path"] != null ? payload["path"].ToString().Trim() : "";
                    bool ok = AddFolderPath(folder);
                    WriteJson(res, ok ? 200 : 400, new Dictionary<string, object>
                    {
                        { "ok", ok },
                        { "message", ok ? folder : "Directory does not exist: " + folder }
                    });
                    return;
                }

                if (method == "POST" && path == "/api/host/folders/remove")
                {
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    string folder = payload.ContainsKey("path") && payload["path"] != null ? payload["path"].ToString().Trim() : "";
                    RemoveFolderPath(folder);
                    WriteJson(res, 200, new Dictionary<string, object> { { "ok", true } });
                    return;
                }

                if (method == "POST" && path == "/api/host/rescan")
                {
                    RescanLibrary();
                    WriteJson(res, 200, new Dictionary<string, object>
                    {
                        { "ok", true },
                        { "itemCount", _catalog.Count }
                    });
                    return;
                }

                if (method == "POST" && (path == "/api/host/config" || path == "/api/host/settings"))
                {
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    bool restartNeeded = false;
                    bool applyRestart = payload.ContainsKey("applyRestart") && payload["applyRestart"] != null && Convert.ToBoolean(payload["applyRestart"]);
                    int nextPort = _state.Port;
                    lock (_syncLock)
                    {
                        if (payload.ContainsKey("serverName") && payload["serverName"] != null && !string.IsNullOrEmpty(payload["serverName"].ToString().Trim()))
                        {
                            _state.ServerName = payload["serverName"].ToString().Trim();
                        }
                        bool clearPin = payload.ContainsKey("clearPin") && payload["clearPin"] != null && Convert.ToBoolean(payload["clearPin"]);
                        if (clearPin)
                        {
                            _state.Pin = "";
                        }
                        else if (payload.ContainsKey("pin") && payload["pin"] != null)
                        {
                            string nextPin = payload["pin"].ToString().Trim();
                            if (!string.IsNullOrEmpty(nextPin)) _state.Pin = nextPin;
                        }
                        if (payload.ContainsKey("port") && payload["port"] != null)
                        {
                            int parsedP;
                            if (int.TryParse(payload["port"].ToString().Trim(), out parsedP) && parsedP >= 1024 && parsedP <= 65535 && parsedP != _state.Port)
                            {
                                _state.Port = parsedP;
                                nextPort = parsedP;
                                restartNeeded = true;
                            }
                        }
                        if (payload.ContainsKey("useHttps") && payload["useHttps"] != null)
                        {
                            bool uh = Convert.ToBoolean(payload["useHttps"]);
                            if (uh != _state.UseHttps)
                            {
                                _state.UseHttps = uh;
                                restartNeeded = true;
                            }
                        }
                        if (payload.ContainsKey("udpDiscoveryEnabled") && payload["udpDiscoveryEnabled"] != null)
                        {
                            _state.UdpDiscoveryEnabled = Convert.ToBoolean(payload["udpDiscoveryEnabled"]);
                        }
                        if (payload.ContainsKey("autoWebFallback") && payload["autoWebFallback"] != null)
                        {
                            _state.AutoWebFallbackOnDecodeFail = Convert.ToBoolean(payload["autoWebFallback"]);
                        }
                        if (payload.ContainsKey("preferWebPlayer") && payload["preferWebPlayer"] != null)
                        {
                            _state.PreferWebTheaterPlayer = Convert.ToBoolean(payload["preferWebPlayer"]);
                        }
                        if (payload.ContainsKey("autoCheckUpdates") && payload["autoCheckUpdates"] != null)
                        {
                            _state.AutoCheckUpdates = Convert.ToBoolean(payload["autoCheckUpdates"]);
                        }
                        if (payload.ContainsKey("retroarchPath") && payload["retroarchPath"] != null)
                        {
                            _state.RetroArchPath = payload["retroarchPath"].ToString().Trim();
                        }
                        if (payload.ContainsKey("retroarchCoresDir") && payload["retroarchCoresDir"] != null)
                        {
                            _state.RetroArchCoresDir = payload["retroarchCoresDir"].ToString().Trim();
                        }
                        if (payload.ContainsKey("preferNativeRetroArch") && payload["preferNativeRetroArch"] != null)
                        {
                            _state.PreferNativeRetroArch = Convert.ToBoolean(payload["preferNativeRetroArch"]);
                        }
                        if (payload.ContainsKey("remoteAccessTailscaleEnabled") && payload["remoteAccessTailscaleEnabled"] != null)
                        {
                            bool nextTs = Convert.ToBoolean(payload["remoteAccessTailscaleEnabled"]);
                            _state.RemoteAccessTailscaleEnabled = nextTs;
                            if (!nextTs)
                            {
                                _tailscaleStatusMessage = "Remote access off";
                            }
                        }
                        if (payload.ContainsKey("transcodeVendor") && payload["transcodeVendor"] != null)
                        {
                            _state.TranscodeVendor = NormalizeTranscodeVendor(payload["transcodeVendor"].ToString());
                        }
                        if (payload.ContainsKey("transcodeCodec") && payload["transcodeCodec"] != null)
                        {
                            _state.TranscodeCodec = NormalizeTranscodeCodec(payload["transcodeCodec"].ToString());
                        }
                        if (payload.ContainsKey("transcodeMaxHeight") && payload["transcodeMaxHeight"] != null)
                        {
                            int mh;
                            if (int.TryParse(payload["transcodeMaxHeight"].ToString(), out mh)) _state.TranscodeMaxHeight = mh;
                        }
                        if (payload.ContainsKey("transcodeBitrate") && payload["transcodeBitrate"] != null)
                        {
                            _state.TranscodeBitrate = NormalizeTranscodeBitrate(payload["transcodeBitrate"].ToString());
                        }
                        if (payload.ContainsKey("transcodeHwDecode") && payload["transcodeHwDecode"] != null)
                        {
                            _state.TranscodeHwDecode = Convert.ToBoolean(payload["transcodeHwDecode"]);
                        }
                        SaveState();
                    }
                    if (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value)
                    {
                        RefreshTailscaleStatusAsync(true, false);
                    }
                    RunOnUi(delegate
                    {
                        if (_txtServerName != null) _txtServerName.Text = _state.ServerName;
                        if (_txtPin != null) _txtPin.Text = "";
                        UpdateQrAndAddressLabels();
                        RefreshSettingsUi();
                    });
                    if (applyRestart && restartNeeded)
                    {
                        ThreadPool.QueueUserWorkItem(delegate
                        {
                            Thread.Sleep(500);
                            RunOnUi(delegate { RestartServerCleanly(); });
                        });
                    }
                    AppendLog("Updated host settings.");
                    WriteJson(res, 200, new Dictionary<string, object>
                    {
                        { "ok", true },
                        { "restartRequired", restartNeeded },
                        { "restarting", applyRestart && restartNeeded },
                        { "useHttps", _state.UseHttps },
                        { "port", nextPort },
                        { "message", restartNeeded ? "Saved settings. Server restart ready to bind updated port/HTTPS." : "Saved host settings." }
                    });
                    return;
                }

                if (method == "POST" && path == "/api/host/transcode/settings")
                {
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    bool doRefresh = payload.ContainsKey("refresh") && payload["refresh"] != null && Convert.ToBoolean(payload["refresh"]);
                    lock (_syncLock)
                    {
                        object vObj = payload.ContainsKey("preferredVendor") ? payload["preferredVendor"] : (payload.ContainsKey("transcodeVendor") ? payload["transcodeVendor"] : null);
                        if (vObj != null) _state.TranscodeVendor = NormalizeTranscodeVendor(vObj.ToString());
                        object cObj = payload.ContainsKey("preferredCodec") ? payload["preferredCodec"] : (payload.ContainsKey("transcodeCodec") ? payload["transcodeCodec"] : null);
                        if (cObj != null) _state.TranscodeCodec = NormalizeTranscodeCodec(cObj.ToString());
                        object hObj = payload.ContainsKey("defaultMaxHeight") ? payload["defaultMaxHeight"] : (payload.ContainsKey("transcodeMaxHeight") ? payload["transcodeMaxHeight"] : null);
                        if (hObj != null)
                        {
                            int mh;
                            if (int.TryParse(hObj.ToString(), out mh)) _state.TranscodeMaxHeight = mh;
                        }
                        object bObj = payload.ContainsKey("defaultBitrate") ? payload["defaultBitrate"] : (payload.ContainsKey("transcodeBitrate") ? payload["transcodeBitrate"] : null);
                        if (bObj != null) _state.TranscodeBitrate = NormalizeTranscodeBitrate(bObj.ToString());
                        object dObj = payload.ContainsKey("hwDecode") ? payload["hwDecode"] : (payload.ContainsKey("transcodeHwDecode") ? payload["transcodeHwDecode"] : null);
                        if (dObj != null) _state.TranscodeHwDecode = Convert.ToBoolean(dObj);
                        SaveState();
                    }
                    Dictionary<string, object> tcResp = new Dictionary<string, object>();
                    tcResp["ok"] = true;
                    tcResp["transcode"] = GetTranscodePayload(doRefresh);
                    WriteJson(res, 200, tcResp);
                    return;
                }

                if (method == "POST" && path == "/api/host/https/generate-cert")
                {
                    int targetPort = _state.Port;
                    string newTp;
                    string certMsg;
                    bool okCert = SelfInstaller.GenerateAndBindSelfSignedHttpsCert(targetPort, _state.HttpsCertThumbprint, out newTp, out certMsg);
                    if (okCert)
                    {
                        lock (_syncLock)
                        {
                            _state.HttpsCertThumbprint = newTp;
                            _state.UseHttps = true;
                            SaveState();
                        }
                        RunOnUi(delegate { RefreshSettingsUi(); });
                    }
                    AppendLog(certMsg);
                    WriteJson(res, okCert ? 200 : 500, new Dictionary<string, object>
                    {
                        { "ok", okCert },
                        { "certPath", newTp },
                        { "keyPath", "" },
                        { "message", certMsg }
                    });
                    return;
                }

                if (method == "POST" && path == "/api/host/quick-code/refresh")
                {
                    RefreshQuickCode();
                    WriteJson(res, 200, new Dictionary<string, object>
                    {
                        { "ok", true },
                        { "quickCode", _quickCode },
                        { "quickPairUri", GetQuickPairUri() }
                    });
                    return;
                }

                if (method == "POST" && path == "/api/host/pick-folder")
                {
                    string picked = PickFolderDialogUiThread();
                    if (!string.IsNullOrEmpty(picked) && AddFolderPath(picked))
                    {
                        WriteJson(res, 200, new Dictionary<string, object> { { "ok", true }, { "path", picked } });
                    }
                    else
                    {
                        WriteJson(res, 200, new Dictionary<string, object> { { "ok", false }, { "cancelled", true } });
                    }
                    return;
                }

                if (method == "POST" && path == "/api/host/metadata-keys")
                {
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    bool updateTmdb = payload.ContainsKey("tmdbApiKey");
                    bool updateOmdb = payload.ContainsKey("omdbApiKey");
                    string tmdbIn = updateTmdb && payload["tmdbApiKey"] != null ? payload["tmdbApiKey"].ToString() : "";
                    string omdbIn = updateOmdb && payload["omdbApiKey"] != null ? payload["omdbApiKey"].ToString() : "";
                    bool tmdbOk;
                    bool omdbOk;
                    SavePrivateMetadataKeys(tmdbIn, omdbIn, updateTmdb, updateOmdb, out tmdbOk, out omdbOk);
                    RunOnUi(delegate { UpdateMetaKeyStatusLabel(); });
                    if (tmdbOk || omdbOk)
                    {
                        TriggerBackgroundEnrichment(false);
                    }
                    AppendLog("Updated private host metadata keys in secrets.env.");
                    WriteJson(res, 200, new Dictionary<string, object>
                    {
                        { "ok", true },
                        { "metadataProvidersConfigured", tmdbOk || omdbOk },
                        { "tmdbConfigured", tmdbOk },
                        { "omdbConfigured", omdbOk }
                    });
                    return;
                }

                if (method == "POST" && path == "/api/host/metadata/enrich-all")
                {
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    bool force = payload.ContainsKey("force") && payload["force"] != null && Convert.ToBoolean(payload["force"]);
                    TriggerBackgroundEnrichment(force);
                    WriteJson(res, 200, new Dictionary<string, object> { { "ok", true }, { "started", true } });
                    return;
                }

                if (method == "POST" && path.StartsWith("/api/host/items/", StringComparison.Ordinal) && path.EndsWith("/metadata", StringComparison.Ordinal))
                {
                    string rawSeg = path.Substring("/api/host/items/".Length);
                    if (rawSeg.EndsWith("/metadata", StringComparison.Ordinal))
                    {
                        rawSeg = rawSeg.Substring(0, rawSeg.Length - "/metadata".Length);
                    }
                    string metaItemId = Uri.UnescapeDataString(rawSeg).Trim('/');
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    string metaAction = payload.ContainsKey("action") && payload["action"] != null
                        ? payload["action"].ToString().Trim().ToLowerInvariant()
                        : "save";
                    if (metaAction == "reset")
                    {
                        Dictionary<string, object> fresh = ResetItemMetadata(metaItemId);
                        RunOnUi(delegate { if (_libraryPage != null && _libraryPage.Visible) RenderActiveTab(); });
                        WriteJson(res, 200, new Dictionary<string, object> { { "ok", true }, { "metadata", fresh } });
                        return;
                    }
                    if (metaAction == "auto")
                    {
                        bool provConfigured;
                        Dictionary<string, object> freshAuto = EnrichItemMetadata(metaItemId, true, out provConfigured);
                        RunOnUi(delegate { if (_libraryPage != null && _libraryPage.Visible) RenderActiveTab(); });
                        WriteJson(res, 200, new Dictionary<string, object>
                        {
                            { "ok", provConfigured && freshAuto != null },
                            { "providerConfigured", provConfigured },
                            { "metadata", freshAuto }
                        });
                        return;
                    }
                    bool manualFlag = !payload.ContainsKey("manual") || payload["manual"] == null || Convert.ToBoolean(payload["manual"]);
                    Dictionary<string, object> savedMeta = ApplyItemMetadata(metaItemId, payload, manualFlag);
                    if (savedMeta == null)
                    {
                        WriteJson(res, 404, new Dictionary<string, object> { { "error", "Item not found" } });
                        return;
                    }
                    RunOnUi(delegate { if (_libraryPage != null && _libraryPage.Visible) RenderActiveTab(); });
                    WriteJson(res, 200, new Dictionary<string, object> { { "ok", true }, { "metadata", savedMeta } });
                    return;
                }

                if (method == "POST" && path == "/api/host/updates/check")
                {
                    Dictionary<string, object> chkRes = CheckGitHubUpdates(true);
                    WriteJson(res, 200, chkRes);
                    return;
                }

                if (method == "POST" && path == "/api/host/updates/prefs")
                {
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    lock (_syncLock)
                    {
                        if (payload.ContainsKey("autoCheckUpdates") && payload["autoCheckUpdates"] != null)
                        {
                            _state.AutoCheckUpdates = Convert.ToBoolean(payload["autoCheckUpdates"]);
                        }
                        if (payload.ContainsKey("dismissStamp") && payload["dismissStamp"] != null)
                        {
                            _state.DismissedUpdateStamp = payload["dismissStamp"].ToString().Trim();
                        }
                        SaveState();
                    }
                    RunOnUi(delegate { RefreshUpdateUi(); });
                    WriteJson(res, 200, GetUpdateStatusDict());
                    return;
                }

                if (method == "POST" && path == "/api/host/updates/install")
                {
                    InstallGitHubUpdateAsync();
                    WriteJson(res, 200, new Dictionary<string, object>
                    {
                        { "ok", true },
                        { "restarting", true },
                        { "message", "Downloading & installing Windows update..." }
                    });
                    return;
                }

                if (path == "/api/host/tailscale")
                {
                    if (method == "POST")
                    {
                        Dictionary<string, object> tsPayload = ParseJsonObject(ReadBody(req));
                        bool tsEnable = tsPayload.ContainsKey("enabled") && tsPayload["enabled"] != null
                            ? Convert.ToBoolean(tsPayload["enabled"])
                            : true;
                        bool interactiveLogin = tsPayload.ContainsKey("login") && tsPayload["login"] != null
                            ? Convert.ToBoolean(tsPayload["login"])
                            : tsEnable;
                        lock (_syncLock)
                        {
                            _state.RemoteAccessTailscaleEnabled = tsEnable;
                            if (!tsEnable) _tailscaleStatusMessage = "Remote access off";
                            SaveState();
                        }
                        if (tsEnable)
                        {
                            RefreshTailscaleStatusAsync(interactiveLogin, false);
                        }
                        else
                        {
                            UpdateQrAndAddressLabels();
                            RefreshSettingsUi();
                        }
                    }
                    Dictionary<string, object> tsResp = new Dictionary<string, object>();
                    lock (_syncLock)
                    {
                        tsResp["ok"] = true;
                        tsResp["enabled"] = (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value);
                        tsResp["installed"] = _tailscaleInstalled;
                        tsResp["loggedIn"] = _tailscaleLoggedIn;
                        tsResp["tailscaleIp"] = _tailscaleIpv4 ?? "";
                        tsResp["tailscaleUrl"] = GetTailscaleUrl();
                        tsResp["status"] = _tailscaleStatusMessage ?? "";
                        tsResp["downloadUrl"] = "https://tailscale.com/download/windows";
                        tsResp["quickPairUri"] = GetQuickPairUri();
                    }
                    WriteJson(res, 200, tsResp);
                    return;
                }

                if (method == "POST" && path == "/api/retroarch/launch")
                {
                    if (!IsLocalLoopback(req))
                    {
                        WriteJson(res, 403, new Dictionary<string, object> { { "error", "Native RetroArch launcher is restricted to localhost" } });
                        return;
                    }
                    Dictionary<string, object> payload = ParseJsonObject(ReadBody(req));
                    string reqItemId = payload.ContainsKey("itemId") && payload["itemId"] != null ? payload["itemId"].ToString().Trim() : "";
                    string reqCoreId = payload.ContainsKey("coreId") && payload["coreId"] != null ? payload["coreId"].ToString().Trim() : "";
                    string reqCorePath = payload.ContainsKey("corePath") && payload["corePath"] != null ? payload["corePath"].ToString().Trim() : "";
                    MediaEntry targetEntry = null;
                    lock (_syncLock)
                    {
                        _catalogById.TryGetValue(reqItemId, out targetEntry);
                    }
                    if (targetEntry == null)
                    {
                        WriteJson(res, 404, new Dictionary<string, object> { { "ok", false }, { "message", "Game item not found." } });
                        return;
                    }
                    string raMsg;
                    bool okRa = LaunchNativeRetroArch(targetEntry, reqCoreId, reqCorePath, out raMsg);
                    WriteJson(res, okRa ? 200 : 400, new Dictionary<string, object> { { "ok", okRa }, { "message", raMsg } });
                    return;
                }

                res.StatusCode = 404;
                res.Close();
            }
            catch (Exception ex)
            {
                try
                {
                    res.StatusCode = 500;
                    res.Close();
                }
                catch { }
                AppendLog("Request error (" + path + "): " + ex.Message);
            }
        }

        private List<Dictionary<string, object>> BuildPublicItems()
        {
            List<Dictionary<string, object>> itemsOut = new List<Dictionary<string, object>>();
            lock (_syncLock)
            {
                string serverName = _state.ServerName;
                Dictionary<string, string> seriesPosterMap = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
                Dictionary<string, string> seriesOverviewMap = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
                Dictionary<string, string> seriesRatingMap = BuildSeriesRatingMap(_catalog, _state.MetadataById);
                foreach (MediaEntry e in _catalog)
                {
                    string sKey = !string.IsNullOrEmpty(e.SeriesName)
                        ? e.SeriesName.Trim()
                        : ((e.MediaType == "SERIES") ? (e.Title ?? "").Trim() : "");
                    if (string.IsNullOrEmpty(sKey)) continue;
                    MediaMetadataInfo m = (_state.MetadataById != null && _state.MetadataById.ContainsKey(e.Id))
                        ? _state.MetadataById[e.Id]
                        : null;
                    string candPoster = (m != null && !string.IsNullOrEmpty(m.SeriesPosterUrl))
                        ? m.SeriesPosterUrl
                        : ((m != null && !string.IsNullOrEmpty(m.PosterUrl)) ? m.PosterUrl : (!string.IsNullOrEmpty(e.PosterPath) ? "/api/artwork/" + e.Id + "?kind=poster" : ""));
                    string candOverview = (m != null && !string.IsNullOrEmpty(m.SeriesOverview))
                        ? m.SeriesOverview
                        : ((m != null && !string.IsNullOrEmpty(m.Overview)) ? m.Overview : "");
                    if (!string.IsNullOrEmpty(candPoster) && !seriesPosterMap.ContainsKey(sKey))
                    {
                        seriesPosterMap[sKey] = candPoster;
                    }
                    if (!string.IsNullOrEmpty(candOverview) && !seriesOverviewMap.ContainsKey(sKey))
                    {
                        seriesOverviewMap[sKey] = candOverview;
                    }
                }

                foreach (MediaEntry entry in _catalog)
                {
                    ItemProgress prog = _state.Progress.ContainsKey(entry.Id) ? _state.Progress[entry.Id] : null;
                    MediaMetadataInfo meta = (_state.MetadataById != null && _state.MetadataById.ContainsKey(entry.Id))
                        ? _state.MetadataById[entry.Id]
                        : null;
                    Dictionary<string, object> d = new Dictionary<string, object>();
                    d["id"] = entry.Id;
                    d["originalTitle"] = entry.Title;
                    d["title"] = (meta != null && !string.IsNullOrEmpty(meta.Title)) ? meta.Title : entry.Title;
                    d["subtitle"] = entry.Subtitle;
                    d["overview"] = (meta != null && !string.IsNullOrEmpty(meta.Overview)) ? meta.Overview : ("Streamed directly from " + serverName);
                    string effType = entry.MediaType;
                    if (meta != null && !string.IsNullOrEmpty(meta.MediaType))
                    {
                        string upperType = meta.MediaType.ToUpperInvariant();
                        if (upperType == "MOVIE" || upperType == "SERIES" || upperType == "EPISODE" || upperType == "VIDEO" || upperType == "GAME")
                        {
                            effType = upperType;
                        }
                    }
                    d["mediaType"] = effType;
                    d["streamUrl"] = "/api/stream/" + entry.Id;
                    string fallbackPoster = !string.IsNullOrEmpty(entry.PosterPath) ? "/api/artwork/" + entry.Id + "?kind=poster" : "";
                    string fallbackBackdrop = !string.IsNullOrEmpty(entry.BackdropPath) ? "/api/artwork/" + entry.Id + "?kind=backdrop" : "";
                    string sKeyItem = !string.IsNullOrEmpty(entry.SeriesName)
                        ? entry.SeriesName.Trim()
                        : ((effType == "SERIES") ? (entry.Title ?? "").Trim() : "");
                    string seriesPoster = (meta != null && !string.IsNullOrEmpty(meta.SeriesPosterUrl))
                        ? meta.SeriesPosterUrl
                        : ((!string.IsNullOrEmpty(sKeyItem) && seriesPosterMap.ContainsKey(sKeyItem)) ? seriesPosterMap[sKeyItem] : "");
                    string seriesOv = (meta != null && !string.IsNullOrEmpty(meta.SeriesOverview))
                        ? meta.SeriesOverview
                        : ((!string.IsNullOrEmpty(sKeyItem) && seriesOverviewMap.ContainsKey(sKeyItem)) ? seriesOverviewMap[sKeyItem] : "");
                    string itemPoster = (meta != null && !string.IsNullOrEmpty(meta.PosterUrl))
                        ? meta.PosterUrl
                        : (!string.IsNullOrEmpty(fallbackPoster) ? fallbackPoster : seriesPoster);

                    string effBackdrop = (meta != null && !string.IsNullOrEmpty(meta.BackdropUrl)) ? meta.BackdropUrl : fallbackBackdrop;
                    if (effType == "EPISODE" && !string.IsNullOrEmpty(seriesPoster) &&
                        string.Equals(effBackdrop, seriesPoster, StringComparison.OrdinalIgnoreCase))
                    {
                        effBackdrop = fallbackBackdrop;
                    }
                    d["posterUrl"] = itemPoster;
                    d["seriesPosterUrl"] = !string.IsNullOrEmpty(seriesPoster) ? seriesPoster : itemPoster;
                    d["seriesOverview"] = seriesOv;
                    d["backdropUrl"] = effBackdrop;
                    d["durationMs"] = prog != null ? prog.DurationMs : 0L;
                    d["playbackPositionMs"] = prog != null ? prog.PlaybackPositionMs : 0L;
                    d["releaseYear"] = (meta != null && meta.ReleaseYear.HasValue) ? meta.ReleaseYear : entry.ReleaseYear;
                    d["communityRating"] = (meta != null) ? meta.CommunityRating : null;
                    d["contentRating"] = ResolveEffectiveContentRating(entry, meta, seriesRatingMap);
                    d["genres"] = (meta != null && meta.Genres != null && meta.Genres.Count > 0)
                        ? meta.Genres.ToArray()
                        : new string[] { entry.Subtitle };
                    d["cast"] = (meta != null && meta.Cast != null) ? meta.Cast.ToArray() : new string[0];
                    d["director"] = (meta != null && !string.IsNullOrEmpty(meta.Director)) ? meta.Director : "";
                    d["imdbId"] = (meta != null && !string.IsNullOrEmpty(meta.ImdbId)) ? meta.ImdbId : "";
                    d["tmdbId"] = (meta != null && !string.IsNullOrEmpty(meta.TmdbId)) ? meta.TmdbId : "";
                    d["metadataProvider"] = (meta != null && !string.IsNullOrEmpty(meta.ProviderName)) ? meta.ProviderName : "";
                    d["isMetadataManual"] = meta != null && meta.IsManualOverride;
                    d["metadataUpdatedAt"] = meta != null ? meta.UpdatedAt : 0L;
                    d["codecBadge"] = entry.CodecBadge;
                    d["romSystem"] = entry.RomSystem ?? "";
                    if (string.Equals(entry.MediaType, "GAME", StringComparison.OrdinalIgnoreCase))
                    {
                        d["syncKey"] = ComputeGameSyncKey(d["title"] != null ? d["title"].ToString() : entry.Title, entry.RomSystem ?? "nes");
                    }
                    string foundSubPath;
                    string foundSubLbl;
                    bool hasSub = FindSubtitleForItem(entry.Id, entry.FilePath, out foundSubPath, out foundSubLbl);
                    d["hasSubtitles"] = hasSub;
                    d["subtitleUrl"] = hasSub ? ("/api/items/" + Uri.EscapeDataString(entry.Id) + "/subtitles") : "";
                    d["subtitleLabel"] = hasSub ? foundSubLbl : "";
                    d["seriesName"] = entry.SeriesName;
                    d["seasonNumber"] = entry.SeasonNumber;
                    d["episodeNumber"] = entry.EpisodeNumber;
                    d["isFavorite"] = prog != null && prog.IsFavorite;
                    d["watchStatus"] = prog != null && !string.IsNullOrEmpty(prog.WatchStatus) ? prog.WatchStatus : "UNWATCHED";
                    d["playCount"] = prog != null ? prog.PlayCount : 0;
                    d["lastPlayedAt"] = prog != null ? prog.LastPlayedAt : 0L;
                    d["addedAt"] = entry.AddedAt;
                    d["fileSizeBytes"] = entry.FileSizeBytes;
                    itemsOut.Add(d);
                }
            }
            return itemsOut;
        }

        private Dictionary<string, object> DiscoverRetroArchSetup()
        {
            string exePath = "";
            string customExe = "";
            string customCores = "";
            bool prefNative = false;
            lock (_syncLock)
            {
                customExe = (_state.RetroArchPath ?? "").Trim();
                customCores = (_state.RetroArchCoresDir ?? "").Trim();
                prefNative = _state.PreferNativeRetroArch.HasValue && _state.PreferNativeRetroArch.Value;
            }

            if (!string.IsNullOrEmpty(customExe) && File.Exists(customExe))
            {
                exePath = customExe;
            }
            else
            {
                string localApp = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
                string appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
                string pf = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
                string pfx86 = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86);
                string[] exeCandidates = new string[]
                {
                    Path.Combine(localApp, "RetroArch\\retroarch.exe"),
                    Path.Combine(appData, "RetroArch\\retroarch.exe"),
                    "C:\\RetroArch-Win64\\retroarch.exe",
                    "C:\\RetroArch\\retroarch.exe",
                    Path.Combine(pf, "RetroArch\\retroarch.exe"),
                    Path.Combine(pfx86, "RetroArch\\retroarch.exe"),
                    Path.Combine(pfx86, "Steam\\steamapps\\common\\RetroArch\\retroarch.exe"),
                    Path.Combine(pf, "Steam\\steamapps\\common\\RetroArch\\retroarch.exe")
                };
                foreach (string cand in exeCandidates)
                {
                    if (!string.IsNullOrEmpty(cand) && File.Exists(cand))
                    {
                        exePath = cand;
                        break;
                    }
                }
            }

            List<string> coreDirs = new List<string>();
            if (!string.IsNullOrEmpty(customCores) && Directory.Exists(customCores))
            {
                coreDirs.Add(customCores);
            }
            if (!string.IsNullOrEmpty(exePath))
            {
                string exeParent = Path.GetDirectoryName(exePath);
                if (!string.IsNullOrEmpty(exeParent))
                {
                    string besideExe = Path.Combine(exeParent, "cores");
                    if (Directory.Exists(besideExe) && !coreDirs.Contains(besideExe)) coreDirs.Add(besideExe);
                }
            }
            string appDataCores = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "RetroArch\\cores");
            if (Directory.Exists(appDataCores) && !coreDirs.Contains(appDataCores)) coreDirs.Add(appDataCores);
            string localAppCores = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "RetroArch\\cores");
            if (Directory.Exists(localAppCores) && !coreDirs.Contains(localAppCores)) coreDirs.Add(localAppCores);

            List<Dictionary<string, object>> coresList = new List<Dictionary<string, object>>();
            HashSet<string> seenIds = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            string[] nesTags = new string[] { "fceumm", "nestopia", "mesen", "quicknes", "bnes" };
            string[] snesTags = new string[] { "snes9x", "bsnes", "mednafen_snes", "higan", "faust" };
            Dictionary<string, string> friendly = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            friendly["fceumm"] = "FCEUmm Libretro";
            friendly["nestopia"] = "Nestopia UE Libretro";
            friendly["mesen"] = "Mesen Libretro";
            friendly["quicknes"] = "QuickNES Libretro";
            friendly["snes9x"] = "Snes9x Libretro";
            friendly["snes9x2010"] = "Snes9x 2010 Libretro";
            friendly["snes9x2005"] = "Snes9x 2005 Libretro";
            friendly["bsnes"] = "bsnes Libretro";
            friendly["bsnes_hd_beta"] = "bsnes-hd Libretro";
            friendly["bsnes_mercury_balanced"] = "bsnes Mercury Balanced";
            friendly["mednafen_snes"] = "Beetle SNES Libretro";

            foreach (string cdir in coreDirs)
            {
                try
                {
                    string[] dlls = Directory.GetFiles(cdir, "*_libretro.dll");
                    Array.Sort(dlls, StringComparer.OrdinalIgnoreCase);
                    foreach (string dllPath in dlls)
                    {
                        string fname = Path.GetFileName(dllPath);
                        if (string.IsNullOrEmpty(fname) || fname.Length <= "_libretro.dll".Length) continue;
                        string coreId = fname.Substring(0, fname.Length - "_libretro.dll".Length).ToLowerInvariant();
                        if (seenIds.Contains(coreId)) continue;
                        string sysKind = "";
                        foreach (string t in nesTags) { if (coreId.Contains(t)) { sysKind = "nes"; break; } }
                        if (string.IsNullOrEmpty(sysKind))
                        {
                            foreach (string t in snesTags) { if (coreId.Contains(t)) { sysKind = "snes"; break; } }
                        }
                        if (string.IsNullOrEmpty(sysKind)) continue;
                        seenIds.Add(coreId);
                        string disp = friendly.ContainsKey(coreId) ? friendly[coreId] : (coreId + " Libretro");
                        coresList.Add(new Dictionary<string, object>
                        {
                            { "id", coreId },
                            { "name", disp },
                            { "system", sysKind },
                            { "path", dllPath }
                        });
                    }
                }
                catch { }
            }

            return new Dictionary<string, object>
            {
                { "installed", !string.IsNullOrEmpty(exePath) },
                { "exePath", exePath },
                { "coresDir", coreDirs.Count > 0 ? coreDirs[0] : "" },
                { "searchDirs", coreDirs },
                { "cores", coresList },
                { "preferNative", prefNative }
            };
        }

        private bool LaunchNativeRetroArch(MediaEntry item, string coreId, string corePath, out string message)
        {
            message = "";
            if (item == null || string.IsNullOrEmpty(item.FilePath) || !File.Exists(item.FilePath))
            {
                message = "ROM file was not found on disk.";
                return false;
            }
            Dictionary<string, object> setup = DiscoverRetroArchSetup();
            string exePath = setup.ContainsKey("exePath") && setup["exePath"] != null ? setup["exePath"].ToString() : "";
            if (string.IsNullOrEmpty(exePath) || !File.Exists(exePath))
            {
                message = "RetroArch desktop app (retroarch.exe) was not found. Configure its path in Settings.";
                return false;
            }

            string romSys = (item.RomSystem ?? "").ToLowerInvariant();
            if (string.IsNullOrEmpty(romSys))
            {
                string b, n;
                InspectRomFile(item.FilePath, out romSys, out b, out n);
            }
            if (romSys != "nes" && romSys != "snes")
            {
                message = "Selected item is not a NES/SNES ROM.";
                return false;
            }

            string chosenCore = "";
            string chosenName = "";
            if (!string.IsNullOrEmpty(corePath) && File.Exists(corePath))
            {
                chosenCore = corePath;
                chosenName = Path.GetFileName(corePath);
            }
            else
            {
                List<Dictionary<string, object>> allCores = setup["cores"] as List<Dictionary<string, object>>;
                if (allCores != null)
                {
                    if (!string.IsNullOrEmpty(coreId))
                    {
                        foreach (Dictionary<string, object> c in allCores)
                        {
                            if (string.Equals(c["id"].ToString(), coreId, StringComparison.OrdinalIgnoreCase))
                            {
                                chosenCore = c["path"].ToString();
                                chosenName = c["name"].ToString();
                                break;
                            }
                        }
                    }
                    if (string.IsNullOrEmpty(chosenCore))
                    {
                        string[] prefs = romSys == "nes"
                            ? new string[] { "nestopia", "fceumm", "mesen", "quicknes" }
                            : new string[] { "snes9x", "bsnes", "snes9x2010", "mednafen_snes" };
                        foreach (string pref in prefs)
                        {
                            foreach (Dictionary<string, object> c in allCores)
                            {
                                if (string.Equals(c["system"].ToString(), romSys, StringComparison.OrdinalIgnoreCase) &&
                                    string.Equals(c["id"].ToString(), pref, StringComparison.OrdinalIgnoreCase))
                                {
                                    chosenCore = c["path"].ToString();
                                    chosenName = c["name"].ToString();
                                    break;
                                }
                            }
                            if (!string.IsNullOrEmpty(chosenCore)) break;
                        }
                        if (string.IsNullOrEmpty(chosenCore))
                        {
                            foreach (Dictionary<string, object> c in allCores)
                            {
                                if (string.Equals(c["system"].ToString(), romSys, StringComparison.OrdinalIgnoreCase))
                                {
                                    chosenCore = c["path"].ToString();
                                    chosenName = c["name"].ToString();
                                    break;
                                }
                            }
                        }
                    }
                }
            }

            if (string.IsNullOrEmpty(chosenCore) || !File.Exists(chosenCore))
            {
                message = "RetroArch was found, but no " + romSys.ToUpperInvariant() + " Libretro core (*_libretro.dll) was found in the cores directory.";
                return false;
            }

            string launchRomPath = item.FilePath;
            if (string.Equals(Path.GetExtension(item.FilePath), ".zip", StringComparison.OrdinalIgnoreCase))
            {
                string innerName;
                string innerSys;
                byte[] romBytes = ExtractRomBytes(item.FilePath, out innerName, out innerSys);
                if (romBytes == null || romBytes.Length == 0)
                {
                    message = "Failed to extract ROM entry from ZIP archive.";
                    return false;
                }
                string tmpDir = Path.Combine(Path.GetTempPath(), "LootStreamRetroArch");
                Directory.CreateDirectory(tmpDir);
                string cleanInner = string.IsNullOrEmpty(innerName) ? ("game." + romSys) : Path.GetFileName(innerName);
                foreach (char bad in Path.GetInvalidFileNameChars())
                {
                    cleanInner = cleanInner.Replace(bad, '_');
                }
                string tmpRom = Path.Combine(tmpDir, item.Id.Substring(0, Math.Min(8, item.Id.Length)) + "_" + cleanInner);
                File.WriteAllBytes(tmpRom, romBytes);
                launchRomPath = tmpRom;
            }

            try
            {
                string cacheDir = GetGameCacheDir();
                string raCacheDir = cacheDir.Replace('\\', '/');
                string appendCfgPath = Path.Combine(cacheDir, "retroarch_autosave.cfg");
                string cfgText = "savestate_auto_save = \"true\"\r\n" +
                    "savestate_auto_load = \"true\"\r\n" +
                    "savestate_directory = \"" + raCacheDir + "\"\r\n" +
                    "savefile_directory = \"" + raCacheDir + "\"\r\n";
                File.WriteAllText(appendCfgPath, cfgText, Encoding.UTF8);

                ProcessStartInfo psi = new ProcessStartInfo();
                psi.FileName = exePath;
                psi.Arguments = "-L \"" + chosenCore + "\" --appendconfig \"" + appendCfgPath + "\" \"" + launchRomPath + "\"";
                psi.WorkingDirectory = Path.GetDirectoryName(exePath) ?? "";
                psi.UseShellExecute = false;
                Process.Start(psi);
                message = "Launched " + item.Title + " via " + chosenName + " (auto-save cached)";
                AppendLog(message);
                return true;
            }
            catch (Exception ex)
            {
                message = "Failed to start RetroArch: " + ex.Message;
                return false;
            }
        }

        private string GetGameCacheDir()
        {
            string baseDir = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            if (string.IsNullOrEmpty(baseDir))
            {
                baseDir = SelfInstaller.GetAppDataDir();
            }
            string dir = Path.Combine(Path.Combine(Path.Combine(baseDir, "LootStreamHost"), "Cache"), "GameSaves");
            Directory.CreateDirectory(dir);
            return dir;
        }

        private static string SanitizeGameCacheKey(string itemId)
        {
            StringBuilder sb = new StringBuilder();
            string raw = (itemId ?? "").Trim();
            for (int i = 0; i < raw.Length && sb.Length < 80; i++)
            {
                char ch = raw[i];
                if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_' || ch == '-')
                {
                    sb.Append(ch);
                }
                else
                {
                    sb.Append('_');
                }
            }
            string key = sb.ToString().Trim('_');
            if (string.IsNullOrEmpty(key))
            {
                key = "game";
            }
            return key;
        }

        private static string ComputeGameSyncKey(string title, string systemName)
        {
            string sysLow = (systemName ?? "nes").Trim().ToLowerInvariant();
            string sysNorm = sysLow.Contains("snes") ? "snes" : "nes";
            string raw = System.Text.RegularExpressions.Regex.Replace((title ?? "").ToLowerInvariant(), @"(\([^)]*\)|\[[^\]]*\])", " ");
            StringBuilder sb = new StringBuilder();
            bool prevUnderscore = false;
            foreach (char ch in raw)
            {
                if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9'))
                {
                    sb.Append(ch);
                    prevUnderscore = false;
                    if (sb.Length >= 64) break;
                }
                else if (!prevUnderscore && sb.Length > 0)
                {
                    sb.Append('_');
                    prevUnderscore = true;
                }
            }
            string slug = sb.ToString().Trim('_');
            if (string.IsNullOrEmpty(slug)) slug = "game";
            return sysNorm + "_" + slug;
        }

        private List<string> ResolveGameCacheKeys(string itemId, string syncKey)
        {
            List<string> keys = new List<string>();
            string cleanSk = (syncKey ?? "").Trim();
            if (string.IsNullOrEmpty(cleanSk))
            {
                lock (_syncLock)
                {
                    MediaEntry e;
                    if (_catalogById.TryGetValue(itemId, out e) && e != null)
                    {
                        cleanSk = ComputeGameSyncKey(e.Title ?? "", e.RomSystem ?? "nes");
                    }
                }
            }
            if (!string.IsNullOrEmpty(cleanSk))
            {
                keys.Add("sk_" + SanitizeGameCacheKey(cleanSk));
            }
            string itemKey = SanitizeGameCacheKey(itemId);
            if (!string.IsNullOrEmpty(itemKey) && !keys.Contains(itemKey))
            {
                keys.Add(itemKey);
            }
            return keys;
        }

        private Dictionary<string, object> LoadGameSavesBundle(string itemId, string syncKey = "")
        {
            Dictionary<string, object> res = new Dictionary<string, object>();
            res["ok"] = true;
            res["itemId"] = itemId;
            res["exists"] = false;
            try
            {
                string cacheDir = GetGameCacheDir();
                List<string> keys = ResolveGameCacheKeys(itemId, syncKey);
                string bestTitle = "";
                string bestSys = "";
                string bestCore = "";
                string bestSk = syncKey ?? "";
                string bestStateB64 = "";
                long bestStateTs = 0L;
                string bestSramB64 = "";
                long bestSramTs = 0L;
                Dictionary<string, object> mergedSlots = new Dictionary<string, object>();

                foreach (string key in keys)
                {
                    string metaPath = Path.Combine(cacheDir, key + ".meta.json");
                    Dictionary<string, object> meta = File.Exists(metaPath)
                        ? ParseJsonObject(File.ReadAllText(metaPath, Encoding.UTF8))
                        : new Dictionary<string, object>();

                    long topTs = meta.ContainsKey("updatedAt") && meta["updatedAt"] != null ? Convert.ToInt64(meta["updatedAt"]) : 0L;
                    if (string.IsNullOrEmpty(bestTitle) && meta.ContainsKey("title") && meta["title"] != null) bestTitle = meta["title"].ToString();
                    if (string.IsNullOrEmpty(bestSys) && meta.ContainsKey("system") && meta["system"] != null) bestSys = meta["system"].ToString();
                    if (string.IsNullOrEmpty(bestCore) && meta.ContainsKey("coreId") && meta["coreId"] != null) bestCore = meta["coreId"].ToString();
                    if (string.IsNullOrEmpty(bestSk) && meta.ContainsKey("syncKey") && meta["syncKey"] != null) bestSk = meta["syncKey"].ToString();

                    string statePath = Path.Combine(cacheDir, key + ".state");
                    if (File.Exists(statePath))
                    {
                        byte[] sb = File.ReadAllBytes(statePath);
                        long sts = meta.ContainsKey("stateUpdatedAt") && meta["stateUpdatedAt"] != null ? Convert.ToInt64(meta["stateUpdatedAt"]) : topTs;
                        if (sts <= 0L) sts = ToUnixMs(File.GetLastWriteTimeUtc(statePath));
                        if (sb.Length > 0 && sts >= bestStateTs)
                        {
                            bestStateB64 = Convert.ToBase64String(sb);
                            bestStateTs = sts;
                        }
                    }

                    string sramPath = Path.Combine(cacheDir, key + ".srm");
                    if (File.Exists(sramPath))
                    {
                        byte[] sr = File.ReadAllBytes(sramPath);
                        long rts = meta.ContainsKey("sramUpdatedAt") && meta["sramUpdatedAt"] != null ? Convert.ToInt64(meta["sramUpdatedAt"]) : topTs;
                        if (rts <= 0L) rts = ToUnixMs(File.GetLastWriteTimeUtc(sramPath));
                        if (sr.Length > 0 && rts >= bestSramTs)
                        {
                            bestSramB64 = Convert.ToBase64String(sr);
                            bestSramTs = rts;
                        }
                    }

                    Dictionary<string, object> slotTsDict = (meta.ContainsKey("slotUpdatedAt") ? meta["slotUpdatedAt"] as Dictionary<string, object> : null);
                    for (int s = 0; s <= 3; s++)
                    {
                        string sp = Path.Combine(cacheDir, key + ".slot" + s + ".state");
                        if (!File.Exists(sp)) continue;
                        byte[] slBytes = File.ReadAllBytes(sp);
                        if (slBytes.Length == 0) continue;
                        long sts = (slotTsDict != null && slotTsDict.ContainsKey(s.ToString()) && slotTsDict[s.ToString()] != null)
                            ? Convert.ToInt64(slotTsDict[s.ToString()])
                            : topTs;
                        if (sts <= 0L) sts = ToUnixMs(File.GetLastWriteTimeUtc(sp));
                        long prevTs = -1L;
                        if (mergedSlots.ContainsKey(s.ToString()))
                        {
                            Dictionary<string, object> prevObj = mergedSlots[s.ToString()] as Dictionary<string, object>;
                            if (prevObj != null && prevObj.ContainsKey("updatedAt")) prevTs = Convert.ToInt64(prevObj["updatedAt"]);
                        }
                        if (sts >= prevTs)
                        {
                            mergedSlots[s.ToString()] = new Dictionary<string, object>
                            {
                                { "slot", s },
                                { "stateBase64", Convert.ToBase64String(slBytes) },
                                { "updatedAt", sts }
                            };
                        }
                    }
                }

                if (string.IsNullOrEmpty(bestStateB64) && string.IsNullOrEmpty(bestSramB64) && mergedSlots.Count == 0)
                {
                    return res;
                }

                long maxSlotTs = 0L;
                foreach (object val in mergedSlots.Values)
                {
                    Dictionary<string, object> sobj = val as Dictionary<string, object>;
                    if (sobj != null && sobj.ContainsKey("updatedAt"))
                    {
                        long vts = Convert.ToInt64(sobj["updatedAt"]);
                        if (vts > maxSlotTs) maxSlotTs = vts;
                    }
                }

                res["exists"] = true;
                res["title"] = bestTitle;
                res["system"] = bestSys;
                res["coreId"] = bestCore;
                res["syncKey"] = bestSk;
                res["updatedAt"] = Math.Max(Math.Max(bestStateTs, bestSramTs), maxSlotTs);
                res["stateUpdatedAt"] = bestStateTs;
                res["sramUpdatedAt"] = bestSramTs;
                res["stateBase64"] = bestStateB64;
                res["sramBase64"] = bestSramB64;
                res["slots"] = mergedSlots;
                return res;
            }
            catch (Exception ex)
            {
                AppendLog("Failed to read game saves bundle: " + ex.Message);
                return res;
            }
        }

        private Dictionary<string, object> SaveGameSavesBundle(string itemId, Dictionary<string, object> payload)
        {
            const int maxBytes = 24 * 1024 * 1024;
            try
            {
                string title = payload.ContainsKey("title") && payload["title"] != null ? payload["title"].ToString().Trim() : "";
                string systemName = payload.ContainsKey("system") && payload["system"] != null ? payload["system"].ToString().Trim() : "";
                string coreId = payload.ContainsKey("coreId") && payload["coreId"] != null ? payload["coreId"].ToString().Trim() : "";
                string syncKey = payload.ContainsKey("syncKey") && payload["syncKey"] != null ? payload["syncKey"].ToString().Trim() : "";

                if (string.IsNullOrEmpty(title) || string.IsNullOrEmpty(systemName) || string.IsNullOrEmpty(syncKey))
                {
                    lock (_syncLock)
                    {
                        MediaEntry e;
                        if (_catalogById.TryGetValue(itemId, out e) && e != null)
                        {
                            if (string.IsNullOrEmpty(title)) title = e.Title ?? "";
                            if (string.IsNullOrEmpty(systemName)) systemName = e.RomSystem ?? "nes";
                        }
                    }
                    if (string.IsNullOrEmpty(syncKey) && !string.IsNullOrEmpty(title))
                    {
                        syncKey = ComputeGameSyncKey(title, string.IsNullOrEmpty(systemName) ? "nes" : systemName);
                    }
                }

                long nowMs = ToUnixMs(DateTime.UtcNow);
                long reqTopTs = payload.ContainsKey("updatedAt") && payload["updatedAt"] != null ? Convert.ToInt64(payload["updatedAt"]) : nowMs;
                long reqStateTs = payload.ContainsKey("stateUpdatedAt") && payload["stateUpdatedAt"] != null ? Convert.ToInt64(payload["stateUpdatedAt"]) : reqTopTs;
                long reqSramTs = payload.ContainsKey("sramUpdatedAt") && payload["sramUpdatedAt"] != null ? Convert.ToInt64(payload["sramUpdatedAt"]) : reqTopTs;

                string stateB64 = payload.ContainsKey("stateBase64") && payload["stateBase64"] != null ? payload["stateBase64"].ToString().Trim() : "";
                string sramB64 = payload.ContainsKey("sramBase64") && payload["sramBase64"] != null ? payload["sramBase64"].ToString().Trim() : "";
                byte[] stateBytes = !string.IsNullOrEmpty(stateB64) ? Convert.FromBase64String(stateB64) : null;
                byte[] sramBytes = !string.IsNullOrEmpty(sramB64) ? Convert.FromBase64String(sramB64) : null;
                if ((stateBytes != null && stateBytes.Length > maxBytes) || (sramBytes != null && sramBytes.Length > maxBytes))
                {
                    return new Dictionary<string, object> { { "ok", false }, { "error", "Save state exceeds cache size limit." } };
                }

                Dictionary<int, byte[]> slotBytesMap = new Dictionary<int, byte[]>();
                Dictionary<int, long> slotTsMap = new Dictionary<int, long>();
                Dictionary<string, object> rawSlots = payload.ContainsKey("slots") ? payload["slots"] as Dictionary<string, object> : null;
                if (rawSlots != null)
                {
                    for (int s = 0; s <= 3; s++)
                    {
                        if (!rawSlots.ContainsKey(s.ToString())) continue;
                        Dictionary<string, object> sobj = rawSlots[s.ToString()] as Dictionary<string, object>;
                        if (sobj == null) continue;
                        string sb64 = sobj.ContainsKey("stateBase64") && sobj["stateBase64"] != null ? sobj["stateBase64"].ToString().Trim() : "";
                        if (!string.IsNullOrEmpty(sb64))
                        {
                            byte[] sb = Convert.FromBase64String(sb64);
                            if (sb.Length > maxBytes) return new Dictionary<string, object> { { "ok", false }, { "error", "Slot exceeds cache size limit." } };
                            slotBytesMap[s] = sb;
                            slotTsMap[s] = sobj.ContainsKey("updatedAt") && sobj["updatedAt"] != null ? Convert.ToInt64(sobj["updatedAt"]) : reqTopTs;
                        }
                    }
                }

                if ((stateBytes == null || stateBytes.Length == 0) && (sramBytes == null || sramBytes.Length == 0) && slotBytesMap.Count == 0)
                {
                    return new Dictionary<string, object> { { "ok", false }, { "error", "No save data provided." } };
                }

                string cacheDir = GetGameCacheDir();
                List<string> keys = ResolveGameCacheKeys(itemId, syncKey);
                foreach (string key in keys)
                {
                    string metaPath = Path.Combine(cacheDir, key + ".meta.json");
                    Dictionary<string, object> exMeta = File.Exists(metaPath)
                        ? ParseJsonObject(File.ReadAllText(metaPath, Encoding.UTF8))
                        : new Dictionary<string, object>();
                    long exTop = exMeta.ContainsKey("updatedAt") && exMeta["updatedAt"] != null ? Convert.ToInt64(exMeta["updatedAt"]) : 0L;
                    long exStateTs = exMeta.ContainsKey("stateUpdatedAt") && exMeta["stateUpdatedAt"] != null ? Convert.ToInt64(exMeta["stateUpdatedAt"]) : exTop;
                    long exSramTs = exMeta.ContainsKey("sramUpdatedAt") && exMeta["sramUpdatedAt"] != null ? Convert.ToInt64(exMeta["sramUpdatedAt"]) : exTop;
                    Dictionary<string, object> exSlotTs = (exMeta.ContainsKey("slotUpdatedAt") ? exMeta["slotUpdatedAt"] as Dictionary<string, object> : null) ?? new Dictionary<string, object>();

                    string statePath = Path.Combine(cacheDir, key + ".state");
                    string sramPath = Path.Combine(cacheDir, key + ".srm");

                    if (stateBytes != null && stateBytes.Length > 0 && (reqStateTs >= exStateTs || !File.Exists(statePath)))
                    {
                        File.WriteAllBytes(statePath, stateBytes);
                        exStateTs = reqStateTs;
                    }
                    if (sramBytes != null && sramBytes.Length > 0 && (reqSramTs >= exSramTs || !File.Exists(sramPath)))
                    {
                        File.WriteAllBytes(sramPath, sramBytes);
                        exSramTs = reqSramTs;
                    }
                    foreach (KeyValuePair<int, byte[]> kv in slotBytesMap)
                    {
                        string sp = Path.Combine(cacheDir, key + ".slot" + kv.Key + ".state");
                        long prevSts = exSlotTs.ContainsKey(kv.Key.ToString()) && exSlotTs[kv.Key.ToString()] != null ? Convert.ToInt64(exSlotTs[kv.Key.ToString()]) : 0L;
                        long newSts = slotTsMap[kv.Key];
                        if (newSts >= prevSts || !File.Exists(sp))
                        {
                            File.WriteAllBytes(sp, kv.Value);
                            exSlotTs[kv.Key.ToString()] = newSts;
                        }
                    }

                    int finalStateSize = File.Exists(statePath) ? (int)(new FileInfo(statePath).Length) : 0;
                    int finalSramSize = File.Exists(sramPath) ? (int)(new FileInfo(sramPath).Length) : 0;
                    long maxSlotUpdated = 0L;
                    foreach (object sv in exSlotTs.Values)
                    {
                        if (sv != null)
                        {
                            long svl = Convert.ToInt64(sv);
                            if (svl > maxSlotUpdated) maxSlotUpdated = svl;
                        }
                    }
                    Dictionary<string, object> meta = new Dictionary<string, object>();
                    meta["itemId"] = itemId;
                    meta["title"] = title;
                    meta["system"] = systemName;
                    meta["coreId"] = coreId;
                    meta["syncKey"] = syncKey;
                    meta["updatedAt"] = Math.Max(Math.Max(exStateTs, exSramTs), maxSlotUpdated);
                    meta["stateUpdatedAt"] = exStateTs;
                    meta["sramUpdatedAt"] = exSramTs;
                    meta["slotUpdatedAt"] = exSlotTs;
                    meta["hasState"] = finalStateSize > 0;
                    meta["hasSram"] = finalSramSize > 0;
                    meta["stateSize"] = finalStateSize;
                    meta["sramSize"] = finalSramSize;
                    File.WriteAllText(metaPath, _json.Serialize(meta), Encoding.UTF8);
                }

                AppendLog("Synced game saves for " + (string.IsNullOrEmpty(title) ? itemId : title));
                return new Dictionary<string, object>
                {
                    { "ok", true },
                    { "itemId", itemId },
                    { "syncKey", syncKey },
                    { "updatedAt", nowMs },
                    { "cacheDir", cacheDir }
                };
            }
            catch (Exception ex)
            {
                return new Dictionary<string, object> { { "ok", false }, { "error", ex.Message } };
            }
        }

        private Dictionary<string, object> LoadGameAutoSave(string itemId, string syncKey = "")
        {
            Dictionary<string, object> bundle = LoadGameSavesBundle(itemId, syncKey);
            if (!bundle.ContainsKey("exists") || !Convert.ToBoolean(bundle["exists"]))
            {
                return new Dictionary<string, object> { { "ok", true }, { "itemId", itemId }, { "exists", false } };
            }
            string st = bundle.ContainsKey("stateBase64") && bundle["stateBase64"] != null ? bundle["stateBase64"].ToString() : "";
            string sr = bundle.ContainsKey("sramBase64") && bundle["sramBase64"] != null ? bundle["sramBase64"].ToString() : "";
            if (string.IsNullOrEmpty(st) && string.IsNullOrEmpty(sr))
            {
                return new Dictionary<string, object> { { "ok", true }, { "itemId", itemId }, { "exists", false } };
            }
            return bundle;
        }

        private Dictionary<string, object> SaveGameAutoSave(string itemId, Dictionary<string, object> payload)
        {
            return SaveGameSavesBundle(itemId, payload);
        }

        private string GetSubtitleCacheDir()
        {
            string baseDir = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            if (string.IsNullOrEmpty(baseDir))
            {
                baseDir = SelfInstaller.GetAppDataDir();
            }
            string dir = Path.Combine(Path.Combine(Path.Combine(baseDir, "LootStreamHost"), "Cache"), "Subtitles");
            Directory.CreateDirectory(dir);
            return dir;
        }

        private static string SubNormTsVtt(string ts)
        {
            string s = (ts ?? "").Trim().Replace(',', '.');
            string[] parts = s.Split(':');
            if (parts.Length == 2)
            {
                return "00:" + parts[0].PadLeft(2, '0') + ":" + parts[1];
            }
            if (parts.Length == 3)
            {
                return parts[0].PadLeft(2, '0') + ":" + parts[1].PadLeft(2, '0') + ":" + parts[2];
            }
            return s;
        }

        private static string SubNormTsSrt(string ts)
        {
            string s = SubNormTsVtt(ts).Replace('.', ',');
            int comma = s.IndexOf(',');
            if (comma < 0) return s + ",000";
            string head = s.Substring(0, comma);
            string tail = s.Substring(comma + 1).PadRight(3, '0');
            if (tail.Length > 3) tail = tail.Substring(0, 3);
            return head + "," + tail;
        }

        private static string ConvertSrtToVtt(string rawText)
        {
            string norm = (rawText ?? "").TrimStart('\ufeff').Replace("\r\n", "\n").Replace("\r", "\n");
            string[] lines = norm.Split('\n');
            StringBuilder sb = new StringBuilder();
            sb.Append("WEBVTT\n\n");
            int i = 0;
            int n = lines.Length;
            while (i < n)
            {
                string line = lines[i].Trim();
                if (line.Length == 0) { i++; continue; }
                int dummyNum;
                if (int.TryParse(line, out dummyNum) && i + 1 < n && lines[i + 1].Contains("-->"))
                {
                    i++;
                    line = lines[i].Trim();
                }
                if (line.Contains("-->"))
                {
                    int arrow = line.IndexOf("-->");
                    string left = line.Substring(0, arrow).Trim();
                    string right = line.Substring(arrow + 3).Trim();
                    string startTok = left.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries)[0];
                    string[] rightToks = right.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries);
                    string endTok = rightToks.Length > 0 ? rightToks[0] : startTok;
                    sb.Append(SubNormTsVtt(startTok) + " --> " + SubNormTsVtt(endTok) + "\n");
                    i++;
                    while (i < n && lines[i].Trim().Length > 0)
                    {
                        sb.Append(lines[i].TrimEnd() + "\n");
                        i++;
                    }
                    sb.Append("\n");
                }
                else
                {
                    i++;
                }
            }
            return sb.ToString();
        }

        private static string ConvertAssToVtt(string rawText)
        {
            string norm = (rawText ?? "").Replace("\r\n", "\n").Replace("\r", "\n");
            StringBuilder sb = new StringBuilder();
            sb.Append("WEBVTT\n\n");
            foreach (string rawLine in norm.Split('\n'))
            {
                if (!rawLine.StartsWith("Dialogue:")) continue;
                string body = rawLine.Substring("Dialogue:".Length);
                string[] cols = body.Split(new char[] { ',' }, 10);
                if (cols.Length < 10) continue;
                string start = SubNormTsVtt(cols[1]);
                string end = SubNormTsVtt(cols[2]);
                string txt = Regex.Replace(cols[9], @"\{[^}]*\}", "").Replace("\\N", "\n").Replace("\\n", "\n").Trim();
                if (txt.Length > 0)
                {
                    sb.Append(start + " --> " + end + "\n");
                    sb.Append(txt + "\n\n");
                }
            }
            return sb.ToString();
        }

        private static string ConvertVttToSrt(string vttText)
        {
            string norm = (vttText ?? "").TrimStart('\ufeff').Replace("\r\n", "\n").Replace("\r", "\n");
            string[] lines = norm.Split('\n');
            StringBuilder sb = new StringBuilder();
            int idx = 1;
            int i = 0;
            int n = lines.Length;
            while (i < n)
            {
                string line = lines[i].Trim();
                if (line.Contains("-->"))
                {
                    int arrow = line.IndexOf("-->");
                    string left = line.Substring(0, arrow).Trim();
                    string right = line.Substring(arrow + 3).Trim();
                    string startTok = left.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries)[0];
                    string[] rightToks = right.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries);
                    string endTok = rightToks.Length > 0 ? rightToks[0] : startTok;
                    i++;
                    List<string> cues = new List<string>();
                    while (i < n && lines[i].Trim().Length > 0)
                    {
                        cues.Add(Regex.Replace(lines[i].TrimEnd(), @"</?[^>]+>", ""));
                        i++;
                    }
                    if (cues.Count > 0)
                    {
                        sb.Append(idx.ToString() + "\n");
                        sb.Append(SubNormTsSrt(startTok) + " --> " + SubNormTsSrt(endTok) + "\n");
                        foreach (string c in cues) sb.Append(c + "\n");
                        sb.Append("\n");
                        idx++;
                    }
                }
                else
                {
                    i++;
                }
            }
            return sb.ToString();
        }

        private static void NormalizeSubtitleContent(string rawContent, string fmtHint, out string vttOut, out string srtOut, out int cueCount)
        {
            string cleaned = (rawContent ?? "").TrimStart('\ufeff').Replace("\r\n", "\n").Replace("\r", "\n");
            string hint = (fmtHint ?? "auto").Trim().ToLowerInvariant();
            if (string.IsNullOrEmpty(cleaned.Trim()))
            {
                vttOut = "WEBVTT\n\n";
                srtOut = "";
                cueCount = 0;
                return;
            }
            if (hint == "ass" || (cleaned.Contains("[Script Info]") && cleaned.Contains("Dialogue:")))
            {
                vttOut = ConvertAssToVtt(cleaned);
            }
            else if (hint == "vtt" || cleaned.TrimStart().ToUpperInvariant().StartsWith("WEBVTT"))
            {
                StringBuilder sb = new StringBuilder();
                sb.Append("WEBVTT\n\n");
                bool inBody = false;
                foreach (string rawLn in cleaned.Split('\n'))
                {
                    string st = rawLn.Trim();
                    if (!inBody)
                    {
                        if (st.ToUpperInvariant().StartsWith("WEBVTT")) inBody = true;
                        continue;
                    }
                    if (st.Contains("-->"))
                    {
                        int arrow = st.IndexOf("-->");
                        string left = st.Substring(0, arrow).Trim();
                        string right = st.Substring(arrow + 3).Trim();
                        string startTok = left.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries)[0];
                        string[] rightToks = right.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries);
                        string endTok = rightToks.Length > 0 ? rightToks[0] : startTok;
                        sb.Append(SubNormTsVtt(startTok) + " --> " + SubNormTsVtt(endTok) + "\n");
                    }
                    else
                    {
                        sb.Append(rawLn.TrimEnd() + "\n");
                    }
                }
                vttOut = sb.ToString().TrimEnd() + "\n";
            }
            else
            {
                vttOut = ConvertSrtToVtt(cleaned);
            }
            srtOut = ConvertVttToSrt(vttOut);
            int cnt = 0;
            foreach (string ln in vttOut.Split('\n'))
            {
                if (ln.Contains("-->")) cnt++;
            }
            cueCount = cnt;
        }

        private bool FindSubtitleForItem(string itemId, string filePath, out string subPath, out string label)
        {
            subPath = "";
            label = "";
            try
            {
                string cacheDir = GetSubtitleCacheDir();
                string key = SanitizeGameCacheKey(itemId);
                string vttCache = Path.Combine(cacheDir, key + ".vtt");
                if (File.Exists(vttCache) && new FileInfo(vttCache).Length > 8)
                {
                    subPath = vttCache;
                    label = "Created Subtitles (VTT)";
                    return true;
                }
                string srtCache = Path.Combine(cacheDir, key + ".srt");
                if (File.Exists(srtCache) && new FileInfo(srtCache).Length > 8)
                {
                    subPath = srtCache;
                    label = "Created Subtitles (SRT)";
                    return true;
                }
                if (!string.IsNullOrEmpty(filePath))
                {
                    string dir = Path.GetDirectoryName(filePath);
                    string stem = Path.GetFileNameWithoutExtension(filePath);
                    string[] exts = new string[] { ".vtt", ".srt", ".ass", ".ssa" };
                    if (!string.IsNullOrEmpty(dir) && Directory.Exists(dir))
                    {
                        foreach (string ext in exts)
                        {
                            string cand = Path.Combine(dir, stem + ext);
                            if (File.Exists(cand) && new FileInfo(cand).Length > 8)
                            {
                                subPath = cand;
                                label = "Sidecar (" + ext.TrimStart('.').ToUpperInvariant() + ")";
                                return true;
                            }
                        }
                        string prefix = stem.ToLowerInvariant() + ".";
                        string[] sibs = Directory.GetFiles(dir);
                        Array.Sort(sibs, StringComparer.OrdinalIgnoreCase);
                        foreach (string sib in sibs)
                        {
                            string nameLow = Path.GetFileName(sib).ToLowerInvariant();
                            string extLow = Path.GetExtension(sib).ToLowerInvariant();
                            if (nameLow.StartsWith(prefix) && (extLow == ".vtt" || extLow == ".srt" || extLow == ".ass" || extLow == ".ssa") && new FileInfo(sib).Length > 8)
                            {
                                subPath = sib;
                                label = "Sidecar (" + extLow.TrimStart('.').ToUpperInvariant() + ")";
                                return true;
                            }
                        }
                    }
                }
            }
            catch { }
            return false;
        }

        private bool GetItemSubtitles(string itemId, string fmt, out string contentOut, out string mimeOut, out string labelOut)
        {
            contentOut = "";
            mimeOut = "text/vtt; charset=utf-8";
            labelOut = "";
            MediaEntry entry = null;
            lock (_syncLock)
            {
                if (_catalogById.ContainsKey(itemId)) entry = _catalogById[itemId];
            }
            if (entry == null) return false;
            string subPath;
            string lbl;
            if (!FindSubtitleForItem(itemId, entry.FilePath, out subPath, out lbl)) return false;
            try
            {
                string raw = File.ReadAllText(subPath, Encoding.UTF8);
                string extHint = Path.GetExtension(subPath).TrimStart('.');
                string vtt;
                string srt;
                int cnt;
                NormalizeSubtitleContent(raw, extHint, out vtt, out srt, out cnt);
                labelOut = lbl;
                if (string.Equals(fmt, "srt", StringComparison.OrdinalIgnoreCase))
                {
                    contentOut = srt;
                    mimeOut = "application/x-subrip; charset=utf-8";
                }
                else
                {
                    contentOut = vtt;
                    mimeOut = "text/vtt; charset=utf-8";
                }
                return true;
            }
            catch { return false; }
        }

        private Dictionary<string, object> SaveItemSubtitles(string itemId, string rawContent, string fmt, string label)
        {
            MediaEntry entry = null;
            lock (_syncLock)
            {
                if (_catalogById.ContainsKey(itemId)) entry = _catalogById[itemId];
            }
            if (entry == null)
            {
                return new Dictionary<string, object> { { "ok", false }, { "error", "Media item not found." } };
            }
            string vtt;
            string srt;
            int cueCount;
            NormalizeSubtitleContent(rawContent, fmt, out vtt, out srt, out cueCount);
            if (cueCount <= 0)
            {
                return new Dictionary<string, object> { { "ok", false }, { "error", "No valid subtitle cues found. Add at least one timestamped line." } };
            }
            try
            {
                string cacheDir = GetSubtitleCacheDir();
                string key = SanitizeGameCacheKey(itemId);
                File.WriteAllText(Path.Combine(cacheDir, key + ".vtt"), vtt, Encoding.UTF8);
                File.WriteAllText(Path.Combine(cacheDir, key + ".srt"), srt, Encoding.UTF8);
                if (!string.IsNullOrEmpty(entry.FilePath))
                {
                    try
                    {
                        string dir = Path.GetDirectoryName(entry.FilePath);
                        string stem = Path.GetFileNameWithoutExtension(entry.FilePath);
                        if (!string.IsNullOrEmpty(dir) && Directory.Exists(dir))
                        {
                            File.WriteAllText(Path.Combine(dir, stem + ".vtt"), vtt, Encoding.UTF8);
                        }
                    }
                    catch { }
                }
                AppendLog("Saved " + cueCount + " subtitle cues for " + entry.Title);
                return new Dictionary<string, object>
                {
                    { "ok", true },
                    { "hasSubtitles", true },
                    { "subtitleUrl", "/api/items/" + Uri.EscapeDataString(itemId) + "/subtitles" },
                    { "subtitleLabel", string.IsNullOrEmpty(label) ? "Created Subtitles (VTT)" : label },
                    { "cueCount", cueCount },
                    { "vttContent", vtt }
                };
            }
            catch (Exception ex)
            {
                return new Dictionary<string, object> { { "ok", false }, { "error", ex.Message } };
            }
        }

        private Dictionary<string, object> DeleteItemSubtitles(string itemId)
        {
            bool removed = false;
            try
            {
                string cacheDir = GetSubtitleCacheDir();
                string key = SanitizeGameCacheKey(itemId);
                string vtt = Path.Combine(cacheDir, key + ".vtt");
                string srt = Path.Combine(cacheDir, key + ".srt");
                if (File.Exists(vtt)) { File.Delete(vtt); removed = true; }
                if (File.Exists(srt)) { File.Delete(srt); removed = true; }
            }
            catch { }
            return new Dictionary<string, object> { { "ok", true }, { "removed", removed } };
        }

        private static string FindWindowsExe(string exeName)
        {
            try
            {
                string pathEnv = Environment.GetEnvironmentVariable("PATH") ?? "";
                foreach (string dir in pathEnv.Split(';'))
                {
                    string d = dir.Trim().Trim('"');
                    if (string.IsNullOrEmpty(d)) continue;
                    string cand = Path.Combine(d, exeName);
                    if (File.Exists(cand)) return cand;
                }
                string userProf = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
                string localApp = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
                string progFiles = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
                string[] extraDirs = new string[]
                {
                    @"C:\ffmpeg\bin",
                    Path.Combine(progFiles, "ffmpeg", "bin"),
                    @"C:\ProgramData\chocolatey\bin",
                    Path.Combine(userProf, "scoop", "shims"),
                    Path.Combine(localApp, "Microsoft", "WinGet", "Links")
                };
                foreach (string ed in extraDirs)
                {
                    if (string.IsNullOrEmpty(ed) || !Directory.Exists(ed)) continue;
                    string cand = Path.Combine(ed, exeName);
                    if (File.Exists(cand)) return cand;
                }
            }
            catch { }
            return null;
        }

        private readonly object _transcodeCacheLock = new object();
        private Dictionary<string, object> _transcodeCapsCache = null;

        private static string NormalizeTranscodeVendor(string raw)
        {
            string val = (raw ?? "").Trim().ToLowerInvariant();
            if (val == "intel" || val == "qsv") return "intel";
            if (val == "amd" || val == "amf" || val == "radeon") return "amd";
            if (val == "sw" || val == "software" || val == "cpu") return "software";
            if (val == "direct" || val == "none" || val == "off") return "direct";
            return "auto";
        }

        private static string NormalizeTranscodeCodec(string raw)
        {
            string val = (raw ?? "").Trim().ToLowerInvariant();
            if (val == "hevc" || val == "h265" || val == "x265") return "hevc";
            return "h264";
        }

        private static string NormalizeTranscodeBitrate(string raw)
        {
            string val = Regex.Replace((raw ?? "").Trim(), @"\s+", "");
            if (Regex.IsMatch(val, @"^\d+(\.\d+)?[kKmM]$")) return val;
            int n;
            if (int.TryParse(val, out n) && n > 0)
            {
                return n <= 60 ? (n + "M") : (n + "k");
            }
            return "8M";
        }

        private static List<Dictionary<string, object>> ScanWindowsGpuDevices()
        {
            List<Dictionary<string, object>> list = new List<Dictionary<string, object>>();
            try
            {
                const string displayClassPath = @"SYSTEM\CurrentControlSet\Control\Class\{4d36e968-e325-11ce-bfc1-08002be10318}";
                using (RegistryKey classKey = Registry.LocalMachine.OpenSubKey(displayClassPath))
                {
                    if (classKey != null)
                    {
                        foreach (string subName in classKey.GetSubKeyNames())
                        {
                            if (!Regex.IsMatch(subName, @"^\d{4}$")) continue;
                            try
                            {
                                using (RegistryKey adapterKey = classKey.OpenSubKey(subName))
                                {
                                    if (adapterKey == null) continue;
                                    object descObj = adapterKey.GetValue("DriverDesc");
                                    string desc = descObj != null ? descObj.ToString().Trim() : "";
                                    if (string.IsNullOrEmpty(desc)) continue;
                                    string low = desc.ToLowerInvariant();
                                    if (low.Contains("intel"))
                                    {
                                        list.Add(new Dictionary<string, object> { { "vendor", "intel" }, { "device", "dxva" }, { "name", desc } });
                                    }
                                    else if (low.Contains("amd") || low.Contains("radeon") || low.Contains("ati "))
                                    {
                                        list.Add(new Dictionary<string, object> { { "vendor", "amd" }, { "device", "dxva" }, { "name", desc } });
                                    }
                                }
                            }
                            catch { }
                        }
                    }
                }
            }
            catch { }
            return list;
        }

        private static bool ProbeWindowsFfmpegEncoder(string ffmpegExe, string encoderArgs)
        {
            try
            {
                ProcessStartInfo psi = new ProcessStartInfo();
                psi.FileName = ffmpegExe;
                psi.Arguments = "-hide_banner -loglevel error -y " + encoderArgs + " -f null NUL";
                psi.UseShellExecute = false;
                psi.CreateNoWindow = true;
                psi.RedirectStandardOutput = true;
                psi.RedirectStandardError = true;
                using (Process p = Process.Start(psi))
                {
                    if (p == null) return false;
                    if (!p.WaitForExit(6000))
                    {
                        try { p.Kill(); } catch { }
                        return false;
                    }
                    return p.ExitCode == 0;
                }
            }
            catch
            {
                return false;
            }
        }

        private Dictionary<string, object> DetectTranscodeCapabilities(bool forceRefresh)
        {
            lock (_transcodeCacheLock)
            {
                if (_transcodeCapsCache != null && !forceRefresh)
                {
                    return new Dictionary<string, object>(_transcodeCapsCache);
                }
            }

            string ffmpegExe = FindWindowsExe("ffmpeg.exe");
            string ffprobeExe = FindWindowsExe("ffprobe.exe");
            List<Dictionary<string, object>> gpuDevices = ScanWindowsGpuDevices();

            HashSet<string> listed = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            if (!string.IsNullOrEmpty(ffmpegExe))
            {
                try
                {
                    ProcessStartInfo psi = new ProcessStartInfo();
                    psi.FileName = ffmpegExe;
                    psi.Arguments = "-hide_banner -encoders";
                    psi.UseShellExecute = false;
                    psi.CreateNoWindow = true;
                    psi.RedirectStandardOutput = true;
                    psi.RedirectStandardError = true;
                    using (Process p = Process.Start(psi))
                    {
                        if (p != null)
                        {
                            string outText = p.StandardOutput.ReadToEnd();
                            p.WaitForExit(4000);
                            foreach (string rawLine in outText.Split(new char[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                            {
                                string trimmed = rawLine.Trim();
                                if (!trimmed.StartsWith("V")) continue;
                                string[] parts = trimmed.Split(new char[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries);
                                if (parts.Length >= 2) listed.Add(parts[1]);
                            }
                        }
                    }
                }
                catch { }
            }

            List<string> intelQsv = new List<string>();
            List<string> amdAmf = new List<string>();
            List<string> swEncs = new List<string>();

            if (!string.IsNullOrEmpty(ffmpegExe))
            {
                string[] qsvCandidates = new string[] { "h264_qsv", "hevc_qsv" };
                foreach (string enc in qsvCandidates)
                {
                    if (listed.Contains(enc) && ProbeWindowsFfmpegEncoder(ffmpegExe, "-f lavfi -i color=c=black:s=256x144:r=24 -frames:v 1 -vf format=nv12 -c:v " + enc))
                    {
                        intelQsv.Add(enc);
                    }
                }
                string[] amfCandidates = new string[] { "h264_amf", "hevc_amf" };
                foreach (string enc in amfCandidates)
                {
                    if (listed.Contains(enc) && ProbeWindowsFfmpegEncoder(ffmpegExe, "-f lavfi -i color=c=black:s=256x144:r=24 -frames:v 1 -vf format=nv12 -c:v " + enc))
                    {
                        amdAmf.Add(enc);
                    }
                }
                string[] swCandidates = new string[] { "libx264", "libx265" };
                foreach (string enc in swCandidates)
                {
                    if (listed.Contains(enc)) swEncs.Add(enc);
                }
            }

            string backendLabel;
            if (intelQsv.Count > 0) backendLabel = "Intel QSV (" + intelQsv[0] + ")";
            else if (amdAmf.Count > 0) backendLabel = "AMD AMF (" + amdAmf[0] + ")";
            else if (swEncs.Count > 0) backendLabel = "Software CPU (" + swEncs[0] + ")";
            else backendLabel = "Unavailable (install ffmpeg.exe)";

            Dictionary<string, object> snap = new Dictionary<string, object>();
            snap["ffmpegAvailable"] = !string.IsNullOrEmpty(ffmpegExe);
            snap["ffprobeAvailable"] = !string.IsNullOrEmpty(ffprobeExe);
            snap["ffmpegPath"] = ffmpegExe ?? "";
            snap["intelAvailable"] = intelQsv.Count > 0;
            snap["amdAvailable"] = amdAmf.Count > 0;
            snap["intelQsvEncoders"] = intelQsv;
            snap["intelVaapiEncoders"] = new List<string>();
            snap["intelEncoders"] = new List<string>(intelQsv);
            snap["amdAmfEncoders"] = amdAmf;
            snap["amdVaapiEncoders"] = new List<string>();
            snap["amdEncoders"] = new List<string>(amdAmf);
            snap["softwareEncoders"] = swEncs;
            snap["gpuDevices"] = gpuDevices;
            snap["activeBackendLabel"] = backendLabel;

            lock (_transcodeCacheLock)
            {
                _transcodeCapsCache = new Dictionary<string, object>(snap);
            }
            return snap;
        }

        private Dictionary<string, object> GetTranscodePayload(bool refresh)
        {
            Dictionary<string, object> caps = DetectTranscodeCapabilities(refresh);
            lock (_syncLock)
            {
                caps["preferredVendor"] = !string.IsNullOrEmpty(_state.TranscodeVendor) ? NormalizeTranscodeVendor(_state.TranscodeVendor) : "auto";
                caps["preferredCodec"] = !string.IsNullOrEmpty(_state.TranscodeCodec) ? NormalizeTranscodeCodec(_state.TranscodeCodec) : "h264";
                caps["defaultMaxHeight"] = _state.TranscodeMaxHeight.HasValue ? _state.TranscodeMaxHeight.Value : 1080;
                caps["defaultBitrate"] = !string.IsNullOrEmpty(_state.TranscodeBitrate) ? NormalizeTranscodeBitrate(_state.TranscodeBitrate) : "8M";
                caps["hwDecode"] = (!_state.TranscodeHwDecode.HasValue || _state.TranscodeHwDecode.Value);
            }
            return caps;
        }

        private static string QuoteCmdArg(string arg)
        {
            if (string.IsNullOrEmpty(arg)) return "\"\"";
            return "\"" + arg.Replace("\"", "\\\"") + "\"";
        }

        private bool ServeTranscodedStream(HttpListenerRequest req, HttpListenerResponse res, MediaEntry entry, bool headOnly)
        {
            Dictionary<string, object> caps = DetectTranscodeCapabilities(false);
            string ffmpegExe = caps.ContainsKey("ffmpegPath") ? (caps["ffmpegPath"] as string ?? "") : "";
            if (string.IsNullOrEmpty(ffmpegExe) || !File.Exists(ffmpegExe))
            {
                return false;
            }

            string prefVendor;
            string defCodec;
            int defHeight;
            string defBitrate;
            bool hwDecode;
            lock (_syncLock)
            {
                prefVendor = NormalizeTranscodeVendor(_state.TranscodeVendor);
                defCodec = NormalizeTranscodeCodec(_state.TranscodeCodec);
                defHeight = _state.TranscodeMaxHeight.HasValue ? _state.TranscodeMaxHeight.Value : 1080;
                defBitrate = NormalizeTranscodeBitrate(_state.TranscodeBitrate);
                hwDecode = (!_state.TranscodeHwDecode.HasValue || _state.TranscodeHwDecode.Value);
            }

            string reqMode = (req.QueryString["mode"] ?? "").Trim().ToLowerInvariant();
            if (string.IsNullOrEmpty(reqMode) || reqMode == "direct" || reqMode == "none" || reqMode == "off") reqMode = prefVendor;
            if (reqMode == "direct" || reqMode == "none" || reqMode == "off") reqMode = "auto";

            string reqCodec = NormalizeTranscodeCodec(req.QueryString["codec"] ?? defCodec);
            int reqHeight = defHeight;
            int parsedH;
            if (!string.IsNullOrEmpty(req.QueryString["maxHeight"]) && int.TryParse(req.QueryString["maxHeight"], out parsedH))
            {
                reqHeight = parsedH;
            }
            string reqBitrate = NormalizeTranscodeBitrate(req.QueryString["bitrate"] ?? defBitrate);
            double startSec = 0.0;
            double parsedStart;
            if (!string.IsNullOrEmpty(req.QueryString["start"]) && double.TryParse(req.QueryString["start"], System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out parsedStart))
            {
                if (parsedStart > 0.0) startSec = parsedStart;
            }
            string reqFmt = (req.QueryString["fmt"] ?? "mp4").Trim().ToLowerInvariant();
            if (reqFmt != "mp4" && reqFmt != "ts") reqFmt = "mp4";
            string outMime = reqFmt == "ts" ? "video/mp2t" : "video/mp4";

            List<string> intelQsv = caps["intelQsvEncoders"] as List<string> ?? new List<string>();
            List<string> amdAmf = caps["amdAmfEncoders"] as List<string> ?? new List<string>();
            List<string> swEncs = caps["softwareEncoders"] as List<string> ?? new List<string>();

            string qsvEnc = (reqCodec == "hevc" && intelQsv.Contains("hevc_qsv")) ? "hevc_qsv" : (intelQsv.Contains("h264_qsv") ? "h264_qsv" : (intelQsv.Count > 0 ? intelQsv[0] : ""));
            string amfEnc = (reqCodec == "hevc" && amdAmf.Contains("hevc_amf")) ? "hevc_amf" : (amdAmf.Contains("h264_amf") ? "h264_amf" : (amdAmf.Count > 0 ? amdAmf[0] : ""));
            string swEnc = (reqCodec == "hevc" && swEncs.Contains("libx265")) ? "libx265" : "libx264";

            List<string> order = new List<string>();
            if (reqMode == "intel" || reqMode == "qsv")
            {
                order.Add("qsv"); order.Add("sw");
            }
            else if (reqMode == "amd" || reqMode == "amf")
            {
                order.Add("amf"); order.Add("sw");
            }
            else if (reqMode == "software" || reqMode == "sw" || reqMode == "cpu")
            {
                order.Add("sw");
            }
            else if (prefVendor == "amd")
            {
                order.Add("amf"); order.Add("qsv"); order.Add("sw");
            }
            else if (prefVendor == "software")
            {
                order.Add("sw");
            }
            else
            {
                order.Add("qsv"); order.Add("amf"); order.Add("sw");
            }

            string scaleExpr = reqHeight >= 240
                ? string.Format(System.Globalization.CultureInfo.InvariantCulture, "scale=-2:min({0}\\,ih)", reqHeight)
                : "scale=trunc(iw/2)*2:trunc(ih/2)*2";
            string seekArg = startSec > 0.1
                ? string.Format(System.Globalization.CultureInfo.InvariantCulture, "-ss {0:F3} ", startSec)
                : "";
            string muxArgs = reqFmt == "ts"
                ? "-f mpegts pipe:1"
                : "-f mp4 -movflags frag_keyframe+empty_moov+default_base_moof pipe:1";
            string audioArgs = "-map 0:v:0 -map 0:a:0? -sn -c:a aac -ac 2 -b:a 192k ";

            List<KeyValuePair<string, string>> candidates = new List<KeyValuePair<string, string>>();
            foreach (string backend in order)
            {
                if (backend == "qsv" && !string.IsNullOrEmpty(qsvEnc))
                {
                    string hwDec = hwDecode ? "-hwaccel auto " : "";
                    string cmd = string.Format(
                        "{0}{1}-i {2} -vf \"{3},format=nv12\" -c:v {4} -preset veryfast -b:v {5} -maxrate {5} -bufsize {5} -g 48 {6}{7}",
                        hwDec, seekArg, QuoteCmdArg(entry.FilePath), scaleExpr, qsvEnc, reqBitrate, audioArgs, muxArgs
                    );
                    candidates.Add(new KeyValuePair<string, string>("Intel QSV (" + qsvEnc + ")", cmd));
                }
                else if (backend == "amf" && !string.IsNullOrEmpty(amfEnc))
                {
                    string hwDec = hwDecode ? "-hwaccel auto " : "";
                    string cmd = string.Format(
                        "{0}{1}-i {2} -vf \"{3},format=nv12\" -c:v {4} -usage transcoding -quality balanced -b:v {5} -maxrate {5} -g 48 {6}{7}",
                        hwDec, seekArg, QuoteCmdArg(entry.FilePath), scaleExpr, amfEnc, reqBitrate, audioArgs, muxArgs
                    );
                    candidates.Add(new KeyValuePair<string, string>("AMD AMF (" + amfEnc + ")", cmd));
                }
                else if (backend == "sw")
                {
                    string cmd = string.Format(
                        "{0}-i {1} -vf \"{2},format=yuv420p\" -c:v {3} -preset veryfast -b:v {4} -maxrate {4} -bufsize {4} -g 48 {5}{6}",
                        seekArg, QuoteCmdArg(entry.FilePath), scaleExpr, swEnc, reqBitrate, audioArgs, muxArgs
                    );
                    candidates.Add(new KeyValuePair<string, string>("Software (" + swEnc + ")", cmd));
                }
            }

            if (headOnly && candidates.Count > 0)
            {
                res.StatusCode = 200;
                res.ContentType = outMime;
                res.AddHeader("Access-Control-Allow-Origin", "*");
                res.AddHeader("Access-Control-Expose-Headers", "X-LootStream-Transcoded, X-LootStream-Transcode-Backend");
                res.AddHeader("X-LootStream-Transcoded", "1");
                res.AddHeader("X-LootStream-Transcode-Backend", candidates[0].Key);
                res.AddHeader("Cache-Control", "no-store");
                res.SendChunked = true;
                res.Close();
                return true;
            }

            foreach (KeyValuePair<string, string> cand in candidates)
            {
                Process proc = null;
                try
                {
                    ProcessStartInfo psi = new ProcessStartInfo();
                    psi.FileName = ffmpegExe;
                    psi.Arguments = "-hide_banner -loglevel error -y " + cand.Value;
                    psi.UseShellExecute = false;
                    psi.CreateNoWindow = true;
                    psi.RedirectStandardOutput = true;
                    psi.RedirectStandardError = true;
                    proc = Process.Start(psi);
                    if (proc == null) continue;

                    byte[] firstBuf = new byte[65536];
                    int firstRead = proc.StandardOutput.BaseStream.Read(firstBuf, 0, firstBuf.Length);
                    if (firstRead <= 0)
                    {
                        try { if (!proc.HasExited) proc.WaitForExit(1500); } catch { }
                        continue;
                    }

                    AppendLog("Hardware/FFmpeg transcode started: " + entry.Title + " via " + cand.Key);
                    res.StatusCode = 200;
                    res.ContentType = outMime;
                    res.AddHeader("Access-Control-Allow-Origin", "*");
                    res.AddHeader("Access-Control-Expose-Headers", "X-LootStream-Transcoded, X-LootStream-Transcode-Backend");
                    res.AddHeader("X-LootStream-Transcoded", "1");
                    res.AddHeader("X-LootStream-Transcode-Backend", cand.Key);
                    res.AddHeader("Cache-Control", "no-store");
                    res.SendChunked = true;
                    res.OutputStream.Write(firstBuf, 0, firstRead);

                    byte[] buf = new byte[65536];
                    int readCount;
                    while ((readCount = proc.StandardOutput.BaseStream.Read(buf, 0, buf.Length)) > 0)
                    {
                        res.OutputStream.Write(buf, 0, readCount);
                    }
                    res.OutputStream.Flush();
                    res.Close();
                    return true;
                }
                catch
                {
                    try { res.Close(); } catch { }
                    return true;
                }
                finally
                {
                    if (proc != null)
                    {
                        try { if (!proc.HasExited) proc.Kill(); } catch { }
                        try { proc.Dispose(); } catch { }
                    }
                }
            }

            return false;
        }

        private static string FormatVttMs(double secVal)
        {
            long msTot = Math.Max(0L, (long)Math.Round(secVal * 1000.0));
            long hh = msTot / 3600000L;
            long mm = (msTot % 3600000L) / 60000L;
            long ss = (msTot % 60000L) / 1000L;
            long ms = msTot % 1000L;
            return string.Format("{0:00}:{1:00}:{2:00}.{3:000}", hh, mm, ss, ms);
        }

        private Dictionary<string, object> GenerateItemSubtitles(string itemId)
        {
            MediaEntry entry = null;
            lock (_syncLock)
            {
                if (_catalogById.ContainsKey(itemId)) entry = _catalogById[itemId];
            }
            if (entry == null || string.IsNullOrEmpty(entry.FilePath) || !File.Exists(entry.FilePath))
            {
                return new Dictionary<string, object> { { "ok", false }, { "error", "Video file not found on host." } };
            }
            string videoPath = entry.FilePath;
            string ffmpegExe = FindWindowsExe("ffmpeg.exe");
            string whisperExe = FindWindowsExe("whisper.exe") ?? FindWindowsExe("whisper-ctranslate2.exe");
            string tmpDir = Path.Combine(Path.GetTempPath(), "LootStreamSubGen_" + Guid.NewGuid().ToString("N").Substring(0, 8));
            Directory.CreateDirectory(tmpDir);
            try
            {
                // 1. Embedded track extraction with ffmpeg
                if (!string.IsNullOrEmpty(ffmpegExe))
                {
                    try
                    {
                        string extVtt = Path.Combine(tmpDir, "extracted.vtt");
                        ProcessStartInfo psi = new ProcessStartInfo();
                        psi.FileName = ffmpegExe;
                        psi.Arguments = "-y -i \"" + videoPath + "\" -map 0:s:0 -f webvtt \"" + extVtt + "\"";
                        psi.UseShellExecute = false;
                        psi.CreateNoWindow = true;
                        using (Process p = Process.Start(psi))
                        {
                            if (p != null && p.WaitForExit(90000) && p.ExitCode == 0 && File.Exists(extVtt))
                            {
                                string raw = File.ReadAllText(extVtt, Encoding.UTF8);
                                Dictionary<string, object> saved = SaveItemSubtitles(itemId, raw, "vtt", "Extracted Track (VTT)");
                                if (saved.ContainsKey("ok") && Convert.ToBoolean(saved["ok"]))
                                {
                                    saved["method"] = "embedded_track";
                                    saved["message"] = "Extracted " + saved["cueCount"] + " embedded subtitle cues.";
                                    return saved;
                                }
                            }
                        }
                    }
                    catch { }
                }

                // 2. Whisper CLI if installed
                if (!string.IsNullOrEmpty(whisperExe))
                {
                    try
                    {
                        ProcessStartInfo psi = new ProcessStartInfo();
                        psi.FileName = whisperExe;
                        psi.Arguments = "\"" + videoPath + "\" --model base --output_format vtt --output_dir \"" + tmpDir + "\"";
                        psi.UseShellExecute = false;
                        psi.CreateNoWindow = true;
                        using (Process p = Process.Start(psi))
                        {
                            if (p != null && p.WaitForExit(300000) && p.ExitCode == 0)
                            {
                                string[] vtts = Directory.GetFiles(tmpDir, "*.vtt");
                                if (vtts.Length > 0)
                                {
                                    string raw = File.ReadAllText(vtts[0], Encoding.UTF8);
                                    Dictionary<string, object> saved = SaveItemSubtitles(itemId, raw, "vtt", "Transcribed (Whisper)");
                                    if (saved.ContainsKey("ok") && Convert.ToBoolean(saved["ok"]))
                                    {
                                        saved["method"] = "whisper_cli";
                                        saved["message"] = "Transcribed " + saved["cueCount"] + " cues with Whisper.";
                                        return saved;
                                    }
                                }
                            }
                        }
                    }
                    catch { }
                }

                // 3. Windows Built-In System.Speech.Recognition on extracted 16kHz PCM WAV (if ffmpeg is available)
                if (!string.IsNullOrEmpty(ffmpegExe))
                {
                    try
                    {
                        string wavPath = Path.Combine(tmpDir, "audio16k.wav");
                        ProcessStartInfo psiWav = new ProcessStartInfo();
                        psiWav.FileName = ffmpegExe;
                        psiWav.Arguments = "-y -i \"" + videoPath + "\" -vn -ac 1 -ar 16000 -c:a pcm_s16le -t 300 \"" + wavPath + "\"";
                        psiWav.UseShellExecute = false;
                        psiWav.CreateNoWindow = true;
                        using (Process pWav = Process.Start(psiWav))
                        {
                            if (pWav != null && pWav.WaitForExit(90000) && File.Exists(wavPath))
                            {
                                Assembly sysSpeech = Assembly.Load("System.Speech, Version=4.0.0.0, Culture=neutral, PublicKeyToken=31bf3856ad364e35");
                                Type recType = sysSpeech.GetType("System.Speech.Recognition.SpeechRecognitionEngine");
                                Type gramType = sysSpeech.GetType("System.Speech.Recognition.DictationGrammar");
                                if (recType != null && gramType != null)
                                {
                                    object engine = Activator.CreateInstance(recType);
                                    object grammar = Activator.CreateInstance(gramType);
                                    recType.GetMethod("LoadGrammar").Invoke(engine, new object[] { grammar });
                                    recType.GetMethod("SetInputToWaveFile", new Type[] { typeof(string) }).Invoke(engine, new object[] { wavPath });
                                    StringBuilder vttSb = new StringBuilder();
                                    vttSb.Append("WEBVTT\n\n");
                                    int cuesFound = 0;
                                    var recMethod = recType.GetMethod("Recognize", Type.EmptyTypes);
                                    while (cuesFound < 500)
                                    {
                                        object resObj = recMethod.Invoke(engine, null);
                                        if (resObj == null) break;
                                        string txt = (resObj.GetType().GetProperty("Text").GetValue(resObj, null) ?? "").ToString().Trim();
                                        object audioInfo = resObj.GetType().GetProperty("Audio").GetValue(resObj, null);
                                        if (txt.Length > 0 && audioInfo != null)
                                        {
                                            TimeSpan startTs = (TimeSpan)audioInfo.GetType().GetProperty("AudioPosition").GetValue(audioInfo, null);
                                            TimeSpan durTs = (TimeSpan)audioInfo.GetType().GetProperty("Duration").GetValue(audioInfo, null);
                                            double stSec = startTs.TotalSeconds;
                                            double enSec = Math.Max(stSec + 0.8, stSec + durTs.TotalSeconds);
                                            vttSb.Append(FormatVttMs(stSec) + " --> " + FormatVttMs(enSec) + "\n");
                                            vttSb.Append(txt + "\n\n");
                                            cuesFound++;
                                        }
                                    }
                                    IDisposable disp = engine as IDisposable;
                                    if (disp != null) disp.Dispose();
                                    if (cuesFound > 0)
                                    {
                                        Dictionary<string, object> saved = SaveItemSubtitles(itemId, vttSb.ToString(), "vtt", "Windows Speech (VTT)");
                                        if (saved.ContainsKey("ok") && Convert.ToBoolean(saved["ok"]))
                                        {
                                            saved["method"] = "windows_speech";
                                            saved["message"] = "Transcribed " + saved["cueCount"] + " cues with Windows Speech Recognition.";
                                            return saved;
                                        }
                                    }
                                }
                            }
                        }
                    }
                    catch { }
                }
            }
            finally
            {
                try { if (Directory.Exists(tmpDir)) Directory.Delete(tmpDir, true); } catch { }
            }

            return new Dictionary<string, object>
            {
                { "ok", false },
                { "hasFfmpeg", !string.IsNullOrEmpty(ffmpegExe) },
                { "hasWhisper", !string.IsNullOrEmpty(whisperExe) },
                { "canUseManualEditor", true },
                { "error", "No embedded subtitle track was found, and Whisper/ffmpeg STT did not produce cues. Import an .SRT/.VTT file or add timestamped cues below." }
            };
        }

        private static void ServeEmbeddedAsset(HttpListenerResponse res, string assetName, string contentType)
        {
            Assembly asm = Assembly.GetExecutingAssembly();
            Stream stream = asm.GetManifestResourceStream(assetName);
            if (stream == null)
            {
                foreach (string resName in asm.GetManifestResourceNames())
                {
                    if (resName.EndsWith("." + assetName, StringComparison.OrdinalIgnoreCase) ||
                        string.Equals(resName, assetName, StringComparison.OrdinalIgnoreCase))
                    {
                        stream = asm.GetManifestResourceStream(resName);
                        break;
                    }
                }
            }

            if (stream == null)
            {
                byte[] fallback = Encoding.UTF8.GetBytes("<html><body><h1>LootStream Windows Host</h1><p>Embedded Web UI asset missing: " + assetName + "</p></body></html>");
                res.StatusCode = 404;
                res.ContentType = "text/html; charset=utf-8";
                res.ContentLength64 = fallback.Length;
                res.OutputStream.Write(fallback, 0, fallback.Length);
                res.Close();
                return;
            }

            using (stream)
            using (MemoryStream ms = new MemoryStream())
            {
                stream.CopyTo(ms);
                byte[] bytes = ms.ToArray();
                res.StatusCode = 200;
                res.ContentType = contentType;
                res.ContentLength64 = bytes.Length;
                res.OutputStream.Write(bytes, 0, bytes.Length);
                res.OutputStream.Flush();
                res.Close();
            }
        }

        private static bool IsLocalLoopback(HttpListenerRequest req)
        {
            return req != null && req.RemoteEndPoint != null && IPAddress.IsLoopback(req.RemoteEndPoint.Address);
        }

        private bool IsValidToken(HttpListenerRequest req)
        {
            lock (_syncLock)
            {
                string auth = req.Headers["Authorization"];
                if (!string.IsNullOrEmpty(auth) && auth.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase))
                {
                    string token = auth.Substring(7).Trim();
                    if (!string.IsNullOrEmpty(token) && _state.ValidTokens.Contains(token)) return true;
                }
                string queryToken = req.QueryString["token"];
                if (!string.IsNullOrEmpty(queryToken) && _state.ValidTokens.Contains(queryToken.Trim())) return true;
                return false;
            }
        }

        private bool IsAuthorized(HttpListenerRequest req)
        {
            lock (_syncLock)
            {
                string auth = req.Headers["Authorization"];
                if (!string.IsNullOrEmpty(auth) && auth.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase))
                {
                    string token = auth.Substring(7).Trim();
                    if (!string.IsNullOrEmpty(token) && _state.ValidTokens.Contains(token)) return true;
                }
                string queryToken = req.QueryString["token"];
                if (!string.IsNullOrEmpty(queryToken) && _state.ValidTokens.Contains(queryToken.Trim())) return true;
                if (_state.RemoteAccessTailscaleEnabled.HasValue && _state.RemoteAccessTailscaleEnabled.Value)
                {
                    return false;
                }
                return string.IsNullOrEmpty(_state.Pin) && _state.ValidTokens.Count == 0;
            }
        }

        private void LoadPrivateMetadataKeys(out string tmdbKey, out string omdbKey)
        {
            tmdbKey = (Environment.GetEnvironmentVariable("TMDB_API_KEY") ?? "").Trim();
            omdbKey = (Environment.GetEnvironmentVariable("OMDB_API_KEY") ?? "").Trim();

            string secretsPath = Path.Combine(SelfInstaller.GetAppDataDir(), "secrets.env");
            if (File.Exists(secretsPath))
            {
                RestrictPathToCurrentUser(secretsPath, false);
                try
                {
                    foreach (string rawLine in File.ReadAllLines(secretsPath, Encoding.UTF8))
                    {
                        string line = rawLine.Trim();
                        if (string.IsNullOrEmpty(line) || line.StartsWith("#")) continue;
                        int eq = line.IndexOf('=');
                        if (eq <= 0) continue;
                        string k = line.Substring(0, eq).Trim();
                        string v = line.Substring(eq + 1).Trim().Trim('"', '\'');
                        if (string.IsNullOrEmpty(v) || v.EndsWith("_DEFAULT_VALUE")) continue;
                        if (k == "TMDB_API_KEY" && string.IsNullOrEmpty(tmdbKey)) tmdbKey = v;
                        else if (k == "OMDB_API_KEY" && string.IsNullOrEmpty(omdbKey)) omdbKey = v;
                    }
                }
                catch { }
            }
            if (tmdbKey.EndsWith("_DEFAULT_VALUE")) tmdbKey = "";
            if (omdbKey.EndsWith("_DEFAULT_VALUE")) omdbKey = "";
        }

        private void GetMetadataProviderStatus(out bool hasTmdb, out bool hasOmdb)
        {
            string tk;
            string ok;
            LoadPrivateMetadataKeys(out tk, out ok);
            hasTmdb = !string.IsNullOrEmpty(tk);
            hasOmdb = !string.IsNullOrEmpty(ok);
        }

        private bool HasPrivateMetadataKeys()
        {
            bool hasTmdb;
            bool hasOmdb;
            GetMetadataProviderStatus(out hasTmdb, out hasOmdb);
            return hasTmdb || hasOmdb;
        }

        private void SavePrivateMetadataKeys(
            string tmdbKey,
            string omdbKey,
            bool updateTmdb,
            bool updateOmdb,
            out bool hasTmdb,
            out bool hasOmdb)
        {
            string curTmdb;
            string curOmdb;
            LoadPrivateMetadataKeys(out curTmdb, out curOmdb);
            string nextTmdb = updateTmdb ? (tmdbKey ?? "").Trim() : curTmdb;
            string nextOmdb = updateOmdb ? (omdbKey ?? "").Trim() : curOmdb;

            string appDir = SelfInstaller.GetAppDataDir();
            Directory.CreateDirectory(appDir);
            RestrictPathToCurrentUser(appDir, true);
            string secretsPath = Path.Combine(appDir, "secrets.env");
            string[] lines = new string[]
            {
                "# LootStream Host Private Metadata Keys (owner-only; never shared over LAN)",
                "TMDB_API_KEY=" + nextTmdb,
                "OMDB_API_KEY=" + nextOmdb
            };
            File.WriteAllLines(secretsPath, lines, Encoding.UTF8);
            RestrictPathToCurrentUser(secretsPath, false);

            if (updateTmdb)
            {
                Environment.SetEnvironmentVariable("TMDB_API_KEY", string.IsNullOrEmpty(nextTmdb) ? null : nextTmdb);
            }
            if (updateOmdb)
            {
                Environment.SetEnvironmentVariable("OMDB_API_KEY", string.IsNullOrEmpty(nextOmdb) ? null : nextOmdb);
            }

            lock (_syncLock)
            {
                _metadataCache.Clear();
            }

            hasTmdb = !string.IsNullOrEmpty(nextTmdb);
            hasOmdb = !string.IsNullOrEmpty(nextOmdb);
        }

        private static string CleanMediaFragment(string raw)
        {
            string work = (raw ?? "").Replace('.', ' ').Replace('_', ' ');
            work = Regex.Replace(work, @"(?i)[\s._-]*(?:S\d{1,2}\s*E\d{1,3}|\d{1,2}[xX]\d{1,3})\b.*$", " ");
            work = Regex.Replace(work, @"(?i)\b(2160p|1080p|720p|480p|4k|uhd|hdr10\+?|hdr|dv|dolby|bluray|blu-ray|bdrip|brrip|web-dl|webdl|webrip|hdtv|dvdrip|remux|proper|repack|extended|unrated|directors?\.?cut|x264|x265|h\.?264|h\.?265|hevc|av1|aac|ac3|eac3|dts|atmos|truehd|10bit|8bit|nf|amzn|dsnp|hmax|gameplay|walkthrough|longplay|playthrough|no commentary)\b.*$", " ");
            work = Regex.Replace(work, @"\[[^\]]*\]|\([^)]*\)", " ");
            work = Regex.Replace(work, @"\s+", " ").Trim(' ', '-', ':', '|');
            return work;
        }

        private void ParseMediaQueryForEntry(MediaEntry entry, out string queryTitle, out int? queryYear, out string mediaKind)
        {
            string mtype = (entry.MediaType ?? "MOVIE").ToUpperInvariant();
            bool isGame = (mtype == "GAME");
            bool isSeries = (!isGame) && (mtype == "SERIES" || mtype == "EPISODE" || !string.IsNullOrEmpty(entry.SeriesName) || entry.SeasonNumber.HasValue);
            string raw = ((mtype == "EPISODE" || isSeries) && !string.IsNullOrEmpty(entry.SeriesName))
                ? entry.SeriesName
                : (entry.Title ?? "");

            if (!isGame && (Regex.IsMatch(raw, @"(?i)[\s._-]*(?:S\d{1,2}\s*E\d{1,3}|\d{1,2}[xX]\d{1,3})\b") ||
                Regex.IsMatch(entry.Title ?? "", @"(?i)[\s._-]*(?:S\d{1,2}\s*E\d{1,3}|\d{1,2}[xX]\d{1,3})\b")))
            {
                isSeries = true;
            }

            string work = CleanMediaFragment(raw);
            queryYear = entry.ReleaseYear;
            if (!queryYear.HasValue)
            {
                Match ym = Regex.Match(raw.Replace('.', ' ').Replace('_', ' '), @"(?:^|[\s._(\[])((?:19|20)\d{2})(?:[\s._)\]]|$)");
                int parsedY;
                if (ym.Success && int.TryParse(ym.Groups[1].Value, out parsedY))
                {
                    queryYear = parsedY;
                }
            }
            if (queryYear.HasValue)
            {
                work = Regex.Replace(work, @"[\[(\s]*" + queryYear.Value + @"[\])\s]*", " ");
                work = Regex.Replace(work, @"\s+", " ").Trim(' ', '-', ':', '|');
            }
            if (string.IsNullOrEmpty(work))
            {
                work = (!string.IsNullOrEmpty(entry.SeriesName) ? entry.SeriesName : (entry.Title ?? "")).Trim();
            }
            queryTitle = work;
            mediaKind = isGame ? "game" : (isSeries ? "tv" : "movie");
        }

        private static string DecodeHtmlEntities(string s)
        {
            if (string.IsNullOrEmpty(s)) return "";
            return s
                .Replace("&amp;", "&")
                .Replace("&apos;", "'")
                .Replace("&#39;", "'")
                .Replace("&#x27;", "'")
                .Replace("&quot;", "\"")
                .Replace("&lt;", "<")
                .Replace("&gt;", ">");
        }

        private string HttpGetTextSafe(string url)
        {
            try
            {
                ServicePointManager.SecurityProtocol |= (SecurityProtocolType)3072;
                HttpWebRequest webReq = (HttpWebRequest)WebRequest.Create(url);
                webReq.Method = "GET";
                webReq.Timeout = 10000;
                webReq.AutomaticDecompression = DecompressionMethods.GZip | DecompressionMethods.Deflate;
                webReq.Accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";
                webReq.UserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
                webReq.Headers["Accept-Language"] = "en-US,en;q=0.9";
                using (HttpWebResponse webRes = (HttpWebResponse)webReq.GetResponse())
                using (Stream stream = webRes.GetResponseStream())
                using (StreamReader reader = new StreamReader(stream, Encoding.UTF8))
                {
                    return reader.ReadToEnd();
                }
            }
            catch
            {
                return "";
            }
        }

        private Dictionary<string, object> HttpGetJsonSafe(string url)
        {
            try
            {
                ServicePointManager.SecurityProtocol |= (SecurityProtocolType)3072;
                HttpWebRequest webReq = (HttpWebRequest)WebRequest.Create(url);
                webReq.Method = "GET";
                webReq.Timeout = 9000;
                webReq.AutomaticDecompression = DecompressionMethods.GZip | DecompressionMethods.Deflate;
                webReq.UserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
                webReq.Headers["Accept-Language"] = "en-US,en;q=0.9";
                using (HttpWebResponse webRes = (HttpWebResponse)webReq.GetResponse())
                using (Stream stream = webRes.GetResponseStream())
                using (StreamReader reader = new StreamReader(stream, Encoding.UTF8))
                {
                    string raw = reader.ReadToEnd();
                    return ParseJsonObject(raw);
                }
            }
            catch
            {
                return null;
            }
        }

        private object[] HttpGetJsonArraySafe(string url)
        {
            try
            {
                ServicePointManager.SecurityProtocol |= (SecurityProtocolType)3072;
                HttpWebRequest webReq = (HttpWebRequest)WebRequest.Create(url);
                webReq.Method = "GET";
                webReq.Timeout = 10000;
                webReq.Accept = "application/vnd.github+json";
                webReq.UserAgent = "LootStream-WindowsHost/" + SelfInstaller.AppVersion;
                using (HttpWebResponse webRes = (HttpWebResponse)webReq.GetResponse())
                using (Stream stream = webRes.GetResponseStream())
                using (StreamReader reader = new StreamReader(stream, Encoding.UTF8))
                {
                    string raw = reader.ReadToEnd();
                    return _json.Deserialize<object[]>(raw);
                }
            }
            catch
            {
                return null;
            }
        }

        private static int[] ParseSemverTuple(string rawTag)
        {
            if (string.IsNullOrEmpty(rawTag)) return null;
            string cleaned = rawTag.Trim().TrimStart('v', 'V');
            Match m = Regex.Match(cleaned, @"^(\d+)\.(\d+)(?:\.(\d+))?");
            if (!m.Success) return null;
            int maj, min, pat = 0;
            if (!int.TryParse(m.Groups[1].Value, out maj)) return null;
            if (!int.TryParse(m.Groups[2].Value, out min)) return null;
            if (m.Groups[3].Success) int.TryParse(m.Groups[3].Value, out pat);
            return new int[] { maj, min, pat };
        }

        private static int CompareSemverTuple(int[] a, int[] b)
        {
            for (int i = 0; i < 3; i++)
            {
                if (a[i] != b[i]) return a[i] > b[i] ? 1 : -1;
            }
            return 0;
        }

        private static long ParseIsoUtcEpochSeconds(string rawIso)
        {
            if (string.IsNullOrEmpty(rawIso)) return 0L;
            try
            {
                DateTime dt = DateTime.Parse(
                    rawIso,
                    System.Globalization.CultureInfo.InvariantCulture,
                    System.Globalization.DateTimeStyles.AdjustToUniversal | System.Globalization.DateTimeStyles.AssumeUniversal
                );
                return (long)(dt.ToUniversalTime() - UnixEpochUtc).TotalSeconds;
            }
            catch
            {
                return 0L;
            }
        }

        private Dictionary<string, object> GetUpdateStatusDict()
        {
            Dictionary<string, object> d = new Dictionary<string, object>();
            bool autoCheck;
            long lastChecked;
            string dismissed;
            lock (_syncLock)
            {
                autoCheck = (!_state.AutoCheckUpdates.HasValue || _state.AutoCheckUpdates.Value);
                lastChecked = _state.LastUpdateCheckAt;
                dismissed = _state.DismissedUpdateStamp ?? "";
            }
            lock (_updateCheckLock)
            {
                d["status"] = _updateStatusCode;
                d["currentVersion"] = SelfInstaller.AppVersion;
                d["installKind"] = SelfInstaller.IsRunningFromInstallDir() ? "installed" : "portable";
                d["autoCheckUpdates"] = autoCheck;
                d["updateAvailable"] = _updateAvailable;
                d["latestTag"] = _updateLatestTag;
                d["releaseName"] = _updateReleaseName;
                d["releaseNotes"] = _updateReleaseNotes;
                d["releaseUrl"] = _updateReleaseUrl;
                d["assetName"] = _updateAssetName;
                d["assetUrl"] = _updateAssetUrl;
                d["assetSize"] = _updateAssetSize;
                d["publishedAt"] = _updatePublishedAt;
                d["releaseStamp"] = _updateReleaseStamp;
                d["lastCheckedAt"] = lastChecked;
                d["dismissed"] = !string.IsNullOrEmpty(_updateReleaseStamp) && string.Equals(_updateReleaseStamp, dismissed, StringComparison.Ordinal);
                d["message"] = _updateMessage;
                d["error"] = _updateError;
            }
            return d;
        }

        private void TriggerBackgroundUpdateCheck(bool manual, int delayMs)
        {
            if (!manual)
            {
                lock (_syncLock)
                {
                    bool autoChk = (!_state.AutoCheckUpdates.HasValue || _state.AutoCheckUpdates.Value);
                    if (!autoChk) return;
                    long nowSec = ToUnixMs(DateTime.UtcNow) / 1000L;
                    if (_state.LastUpdateCheckAt > 0 && (nowSec - _state.LastUpdateCheckAt) < UpdateCheckIntervalSeconds)
                    {
                        return;
                    }
                }
            }
            ThreadPool.QueueUserWorkItem(delegate
            {
                if (delayMs > 0) Thread.Sleep(delayMs);
                CheckGitHubUpdates(manual);
            });
        }

        private Dictionary<string, object> CheckGitHubUpdates(bool manual)
        {
            if (_isCheckingUpdates && !manual) return GetUpdateStatusDict();
            _isCheckingUpdates = true;
            try
            {
                lock (_updateCheckLock)
                {
                    _updateStatusCode = "checking";
                    _updateError = "";
                    if (manual) _updateMessage = "Checking GitHub Releases for updates...";
                }
                RunOnUi(RefreshUpdateUi);

                if (manual)
                {
                    lock (_syncLock) { _state.DismissedUpdateStamp = ""; SaveState(); }
                }

                string apiUrl = "https://api.github.com/repos/" + DefaultGitHubRepo + "/releases?per_page=8";
                object[] rawReleases = HttpGetJsonArraySafe(apiUrl);
                if (rawReleases == null || rawReleases.Length == 0)
                {
                    Dictionary<string, object> latestRel = HttpGetJsonSafe("https://api.github.com/repos/" + DefaultGitHubRepo + "/releases/latest");
                    if (latestRel != null) rawReleases = new object[] { latestRel };
                }
                if (rawReleases == null)
                {
                    lock (_updateCheckLock)
                    {
                        _updateStatusCode = "error";
                        _updateError = "Unable to reach GitHub Releases API.";
                        _updateMessage = "Could not reach GitHub API (you can still click Download & Install Latest).";
                    }
                    RunOnUi(RefreshUpdateUi);
                    return GetUpdateStatusDict();
                }

                Dictionary<string, object> chosenRel = null;
                Dictionary<string, object> chosenAsset = null;
                foreach (object itemObj in rawReleases)
                {
                    Dictionary<string, object> rel = itemObj as Dictionary<string, object>;
                    if (rel == null) continue;
                    bool isDraft = rel.ContainsKey("draft") && rel["draft"] != null && Convert.ToBoolean(rel["draft"]);
                    bool isPre = rel.ContainsKey("prerelease") && rel["prerelease"] != null && Convert.ToBoolean(rel["prerelease"]);
                    if (isDraft || isPre) continue;

                    object[] assets = rel.ContainsKey("assets") ? (rel["assets"] as object[]) : null;
                    Dictionary<string, object> exeAsset = null;
                    if (assets != null)
                    {
                        foreach (object aObj in assets)
                        {
                            Dictionary<string, object> a = aObj as Dictionary<string, object>;
                            if (a == null) continue;
                            string aName = a.ContainsKey("name") && a["name"] != null ? a["name"].ToString() : "";
                            string dlUrl = a.ContainsKey("browser_download_url") && a["browser_download_url"] != null ? a["browser_download_url"].ToString() : "";
                            if (string.IsNullOrEmpty(dlUrl)) continue;
                            if (string.Equals(aName, "LootStreamHost-Setup.exe", StringComparison.OrdinalIgnoreCase))
                            {
                                exeAsset = a;
                                break;
                            }
                            if (exeAsset == null && aName.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                            {
                                exeAsset = a;
                            }
                        }
                    }

                    if (exeAsset != null)
                    {
                        chosenRel = rel;
                        chosenAsset = exeAsset;
                        break;
                    }
                    if (chosenRel == null) chosenRel = rel;
                }

                long nowEpochSec = ToUnixMs(DateTime.UtcNow) / 1000L;
                if (chosenRel == null)
                {
                    lock (_syncLock)
                    {
                        _state.LastUpdateCheckAt = nowEpochSec;
                        SaveState();
                    }
                    lock (_updateCheckLock)
                    {
                        _updateStatusCode = "up_to_date";
                        _updateAvailable = false;
                        _updateMessage = "LootStream Windows Host v" + SelfInstaller.AppVersion + " is up to date.";
                        _updateError = "";
                    }
                    RunOnUi(RefreshUpdateUi);
                    return GetUpdateStatusDict();
                }

                string tag = chosenRel.ContainsKey("tag_name") && chosenRel["tag_name"] != null ? chosenRel["tag_name"].ToString().Trim() : "";
                string relName = chosenRel.ContainsKey("name") && chosenRel["name"] != null ? chosenRel["name"].ToString().Trim() : tag;
                if (string.IsNullOrEmpty(relName)) relName = "Latest Release";
                string relNotes = chosenRel.ContainsKey("body") && chosenRel["body"] != null ? chosenRel["body"].ToString().Trim() : "";
                string relUrl = chosenRel.ContainsKey("html_url") && chosenRel["html_url"] != null ? chosenRel["html_url"].ToString().Trim() : ("https://github.com/" + DefaultGitHubRepo + "/releases");
                string publishedAt = chosenRel.ContainsKey("published_at") && chosenRel["published_at"] != null ? chosenRel["published_at"].ToString().Trim() : "";

                string assetName = chosenAsset != null && chosenAsset.ContainsKey("name") && chosenAsset["name"] != null ? chosenAsset["name"].ToString() : "";
                string assetUrl = chosenAsset != null && chosenAsset.ContainsKey("browser_download_url") && chosenAsset["browser_download_url"] != null ? chosenAsset["browser_download_url"].ToString() : "";
                long assetSize = chosenAsset != null && chosenAsset.ContainsKey("size") && chosenAsset["size"] != null ? Convert.ToInt64(chosenAsset["size"]) : 0L;
                string assetUpdated = chosenAsset != null && chosenAsset.ContainsKey("updated_at") && chosenAsset["updated_at"] != null
                    ? chosenAsset["updated_at"].ToString()
                    : publishedAt;

                int[] localSem = ParseSemverTuple(SelfInstaller.AppVersion) ?? new int[] { 1, 2, 0 };
                int[] remoteSem = ParseSemverTuple(tag);
                string installedStamp;
                lock (_syncLock)
                {
                    installedStamp = _state.InstalledUpdateStamp ?? "";
                }

                string releaseStamp;
                bool isNewer;
                if (remoteSem != null)
                {
                    releaseStamp = tag;
                    isNewer = (CompareSemverTuple(remoteSem, localSem) > 0) && !string.Equals(releaseStamp, installedStamp, StringComparison.Ordinal);
                }
                else
                {
                    releaseStamp = tag + ":" + assetUpdated;
                    long remoteEpoch = ParseIsoUtcEpochSeconds(!string.IsNullOrEmpty(assetUpdated) ? assetUpdated : publishedAt);
                    long localExeEpoch = 0L;
                    try
                    {
                        DateTime lw = File.GetLastWriteTimeUtc(Application.ExecutablePath);
                        localExeEpoch = (long)(lw - UnixEpochUtc).TotalSeconds;
                    }
                    catch { }
                    isNewer = !string.IsNullOrEmpty(assetUrl) && (remoteEpoch > localExeEpoch + 300L) && !string.Equals(releaseStamp, installedStamp, StringComparison.Ordinal);
                }

                lock (_syncLock)
                {
                    _state.LastUpdateCheckAt = nowEpochSec;
                    SaveState();
                }

                lock (_updateCheckLock)
                {
                    _updateStatusCode = isNewer ? "update_available" : "up_to_date";
                    _updateAvailable = isNewer;
                    _updateLatestTag = tag;
                    _updateReleaseName = relName;
                    _updateReleaseNotes = relNotes.Length > 2000 ? relNotes.Substring(0, 2000) : relNotes;
                    _updateReleaseUrl = relUrl;
                    _updateAssetName = assetName;
                    _updateAssetUrl = assetUrl;
                    _updateAssetSize = assetSize;
                    _updatePublishedAt = publishedAt;
                    _updateReleaseStamp = releaseStamp;
                    _updateMessage = isNewer
                        ? ("Update available: " + relName + " (" + (!string.IsNullOrEmpty(assetName) ? assetName : tag) + ")")
                        : ("LootStream Windows Host v" + SelfInstaller.AppVersion + " is up to date.");
                    _updateError = "";
                }

                if (isNewer) AppendLog("GitHub update available: " + relName);
                else if (manual) AppendLog("Checked GitHub Releases: up to date (v" + SelfInstaller.AppVersion + ").");
                RunOnUi(RefreshUpdateUi);
                return GetUpdateStatusDict();
            }
            finally
            {
                _isCheckingUpdates = false;
            }
        }

        private void RefreshUpdateUi()
        {
            if (this.IsDisposed) return;
            bool avail;
            bool dismissed;
            string relName;
            string assetName;
            string msg;
            string status;
            lock (_updateCheckLock)
            {
                avail = _updateAvailable;
                relName = _updateReleaseName;
                assetName = _updateAssetName;
                msg = _updateMessage;
                status = _updateStatusCode;
                lock (_syncLock)
                {
                    dismissed = !string.IsNullOrEmpty(_updateReleaseStamp) && string.Equals(_updateReleaseStamp, _state.DismissedUpdateStamp, StringComparison.Ordinal);
                    if (_chkAutoCheckUpdates != null && !_chkAutoCheckUpdates.IsDisposed)
                    {
                        _chkAutoCheckUpdates.Checked = (!_state.AutoCheckUpdates.HasValue || _state.AutoCheckUpdates.Value);
                    }
                }
            }

            if (_btnUpdatesTop != null && !_btnUpdatesTop.IsDisposed)
            {
                if (_isInstallingUpdate)
                {
                    _btnUpdatesTop.Text = "Updating...";
                    _btnUpdatesTop.ForeColor = _cyan;
                    _btnUpdatesTop.PillBorderColor = _cyan;
                }
                else if (avail)
                {
                    _btnUpdatesTop.Text = "Update Ready!";
                    _btnUpdatesTop.ForeColor = _green;
                    _btnUpdatesTop.PillBorderColor = _green;
                }
                else if (status == "checking")
                {
                    _btnUpdatesTop.Text = "Checking...";
                    _btnUpdatesTop.ForeColor = _cyan;
                    _btnUpdatesTop.PillBorderColor = _border;
                }
                else
                {
                    _btnUpdatesTop.Text = "Updates v" + SelfInstaller.AppVersion;
                    _btnUpdatesTop.ForeColor = _cyan;
                    _btnUpdatesTop.PillBorderColor = Color.FromArgb(40, 96, 140);
                }
                _btnUpdatesTop.Invalidate();
            }

            if (_updateBannerHost != null && !_updateBannerHost.IsDisposed)
            {
                if (avail && !dismissed && !_isFullscreen)
                {
                    _lblUpdateBannerTitle.Text = "GitHub Update Available: " + relName;
                    _lblUpdateBannerSub.Text = !string.IsNullOrEmpty(assetName)
                        ? ("Ready to download & install " + assetName + " silently from GitHub Releases.")
                        : "A newer LootStream Host release is available on GitHub Releases.";
                    _updateBannerHost.Visible = true;
                }
                else
                {
                    _updateBannerHost.Visible = false;
                }
            }

            if (_lblUpdateCardStatus != null && !_lblUpdateCardStatus.IsDisposed)
            {
                _lblUpdateCardStatus.Text = "Installed v" + SelfInstaller.AppVersion + "  |  " + msg;
                _lblUpdateCardStatus.ForeColor = avail ? _green : (status == "error" ? _gold : _cyan);
            }
            if (_btnInstallUpdateCard != null && !_btnInstallUpdateCard.IsDisposed)
            {
                _btnInstallUpdateCard.Visible = true;
                _btnInstallUpdateCard.Enabled = !_isInstallingUpdate;
                CyberPillButton pbInst = _btnInstallUpdateCard as CyberPillButton;
                if (_isInstallingUpdate)
                {
                    _btnInstallUpdateCard.Text = "Downloading Update...";
                    _btnInstallUpdateCard.BackColor = _tintCyan;
                    _btnInstallUpdateCard.ForeColor = _cyan;
                    if (pbInst != null)
                    {
                        pbInst.GradientStartColor = Color.Empty;
                        pbInst.GradientEndColor = Color.Empty;
                        pbInst.PillBorderColor = _cyan;
                    }
                }
                else if (avail)
                {
                    _btnInstallUpdateCard.Text = "Download & Install Update";
                    _btnInstallUpdateCard.BackColor = _green;
                    _btnInstallUpdateCard.ForeColor = _bg;
                    if (pbInst != null)
                    {
                        pbInst.GradientStartColor = _green;
                        pbInst.GradientEndColor = _cyan;
                        pbInst.PillBorderColor = _cyan;
                    }
                }
                else
                {
                    _btnInstallUpdateCard.Text = "Download & Install Latest";
                    _btnInstallUpdateCard.BackColor = _tintGreen;
                    _btnInstallUpdateCard.ForeColor = _green;
                    if (pbInst != null)
                    {
                        pbInst.GradientStartColor = Color.Empty;
                        pbInst.GradientEndColor = Color.Empty;
                        pbInst.PillBorderColor = _green;
                    }
                }
                _btnInstallUpdateCard.Invalidate();
            }
        }

        private void OpenGitHubReleasePage()
        {
            string url = _updateReleaseUrl;
            if (string.IsNullOrEmpty(url)) url = "https://github.com/" + DefaultGitHubRepo + "/releases";
            try
            {
                Process.Start(new ProcessStartInfo { FileName = url, UseShellExecute = true });
            }
            catch { }
        }

        private void DismissAvailableUpdate()
        {
            lock (_syncLock)
            {
                _state.DismissedUpdateStamp = _updateReleaseStamp ?? "";
                SaveState();
            }
            RefreshUpdateUi();
        }

        private void InstallGitHubUpdateAsync()
        {
            if (_isInstallingUpdate) return;
            _isInstallingUpdate = true;
            RefreshUpdateUi();
            AppendLog("Starting GitHub update download...");

            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    string dlUrl;
                    string stamp;
                    string relUrl;
                    lock (_updateCheckLock)
                    {
                        dlUrl = _updateAssetUrl;
                        stamp = _updateReleaseStamp;
                        relUrl = _updateReleaseUrl;
                    }
                    if (string.IsNullOrEmpty(dlUrl))
                    {
                        CheckGitHubUpdates(true);
                        lock (_updateCheckLock)
                        {
                            dlUrl = _updateAssetUrl;
                            stamp = _updateReleaseStamp;
                            relUrl = _updateReleaseUrl;
                        }
                    }
                    if (string.IsNullOrEmpty(dlUrl))
                    {
                        dlUrl = "https://github.com/" + DefaultGitHubRepo + "/releases/latest/download/LootStreamHost-Setup.exe";
                        if (string.IsNullOrEmpty(stamp)) stamp = "latest-direct";
                    }
                    if (!dlUrl.StartsWith("https://github.com/", StringComparison.OrdinalIgnoreCase) &&
                        !dlUrl.StartsWith("https://objects.githubusercontent.com/", StringComparison.OrdinalIgnoreCase))
                    {
                        _isInstallingUpdate = false;
                        RunOnUi(delegate
                        {
                            RefreshUpdateUi();
                            MessageBox.Show(this, "No Windows setup executable was found on this GitHub Release. Opening releases page.", "LootStream Auto-Updater", MessageBoxButtons.OK, MessageBoxIcon.Information);
                            OpenGitHubReleasePage();
                        });
                        return;
                    }

                    string tempExe = Path.Combine(Path.GetTempPath(), "LootStreamHost-Update.exe");
                    if (File.Exists(tempExe))
                    {
                        try { File.Delete(tempExe); } catch { }
                    }

                    ServicePointManager.SecurityProtocol |= (SecurityProtocolType)3072;
                    HttpWebRequest dlReq = (HttpWebRequest)WebRequest.Create(dlUrl);
                    dlReq.Method = "GET";
                    dlReq.Timeout = 90000;
                    dlReq.AllowAutoRedirect = true;
                    dlReq.UserAgent = "LootStream-WindowsHost/" + SelfInstaller.AppVersion;

                    using (HttpWebResponse dlRes = (HttpWebResponse)dlReq.GetResponse())
                    using (Stream netStream = dlRes.GetResponseStream())
                    using (FileStream fs = new FileStream(tempExe, FileMode.Create, FileAccess.Write, FileShare.None))
                    {
                        byte[] buffer = new byte[65536];
                        int read;
                        while ((read = netStream.Read(buffer, 0, buffer.Length)) > 0)
                        {
                            fs.Write(buffer, 0, read);
                        }
                    }

                    byte[] sig = new byte[2];
                    long dlBytes = 0;
                    try
                    {
                        FileInfo fi = new FileInfo(tempExe);
                        dlBytes = fi.Length;
                        using (FileStream checkFs = new FileStream(tempExe, FileMode.Open, FileAccess.Read, FileShare.Read))
                        {
                            if (checkFs.Length >= 2) checkFs.Read(sig, 0, 2);
                        }
                    }
                    catch { }
                    if (dlBytes < 16384 || sig[0] != 0x4D || sig[1] != 0x5A)
                    {
                        try { File.Delete(tempExe); } catch { }
                        throw new InvalidOperationException("Downloaded file is not a valid Windows executable.");
                    }

                    lock (_syncLock)
                    {
                        _state.InstalledUpdateStamp = stamp ?? "";
                        SaveState();
                    }

                    AppendLog("Downloaded installer cleanly. Applying update and restarting...");
                    int currentPid = Process.GetCurrentProcess().Id;
                    string args = (SelfInstaller.IsRunningFromInstallDir() || SelfInstaller.IsAlreadyInstalled())
                        ? ("--install --silent --relaunch --wait-pid " + currentPid)
                        : ("--relaunch --wait-pid " + currentPid);

                    Process.Start(new ProcessStartInfo
                    {
                        FileName = tempExe,
                        Arguments = args,
                        UseShellExecute = true
                    });

                    RunOnUi(delegate
                    {
                        try { this.Close(); } catch { Application.Exit(); }
                    });
                }
                catch (Exception ex)
                {
                    _isInstallingUpdate = false;
                    AppendLog("Auto-update error: " + ex.Message);
                    RunOnUi(delegate
                    {
                        RefreshUpdateUi();
                        MessageBox.Show(this, "Auto-update failed: " + ex.Message + "\nYou can download manually from GitHub Releases.", "LootStream Auto-Updater", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    });
                }
            });
        }

        private static string ResizeImdbImage(string rawUrl, bool dataSaver)
        {
            string u = (rawUrl ?? "").Trim();
            if (string.IsNullOrEmpty(u)) return "";
            if (u.StartsWith("http://", StringComparison.OrdinalIgnoreCase))
            {
                u = "https://" + u.Substring(7);
            }
            int targetW = dataSaver ? 320 : 480;
            u = Regex.Replace(u, @"\._V1_[^/]*?(\.\w+)$", "._V1_UX" + targetW + "_$1");
            return u;
        }

        private static string ImdbQidToMediaType(string rawQid)
        {
            string q = (rawQid ?? "").Trim().ToLowerInvariant();
            if (q == "tvseries" || q == "tvminiseries" || q == "tvepisode" || q == "tv series" || q == "tv mini series") return "SERIES";
            if (q == "videogame" || q == "video game") return "GAME";
            if (q == "movie" || q == "tvmovie" || q == "short" || q == "tvspecial" || q == "video" || q == "feature") return "MOVIE";
            return "";
        }

        private List<Dictionary<string, object>> SearchImdbSuggestions(string title, string mediaKind, int? year, bool dataSaver)
        {
            List<Dictionary<string, object>> preferred = new List<Dictionary<string, object>>();
            List<Dictionary<string, object>> secondary = new List<Dictionary<string, object>>();
            string clean = Regex.Replace((title ?? "").Trim(), @"\s+", " ");
            if (string.IsNullOrEmpty(clean)) return preferred;

            char firstChar = 'x';
            for (int i = 0; i < clean.Length; i++)
            {
                if (char.IsLetterOrDigit(clean[i]))
                {
                    firstChar = char.ToLowerInvariant(clean[i]);
                    break;
                }
            }

            string url = "https://v3.sg.media-imdb.com/suggestion/" + firstChar + "/" + Uri.EscapeDataString(clean) + ".json";
            Dictionary<string, object> res = HttpGetJsonSafe(url);
            System.Collections.ArrayList rows = (res != null && res.ContainsKey("d")) ? res["d"] as System.Collections.ArrayList : null;
            if (rows == null) return preferred;

            string reqKind = (mediaKind ?? "all").Trim().ToLowerInvariant();
            foreach (object rowObj in rows)
            {
                Dictionary<string, object> item = rowObj as Dictionary<string, object>;
                if (item == null) continue;
                string iid = item.ContainsKey("id") && item["id"] != null ? item["id"].ToString().Trim() : "";
                if (!iid.StartsWith("tt", StringComparison.OrdinalIgnoreCase)) continue;

                string qidStr = item.ContainsKey("qid") && item["qid"] != null
                    ? item["qid"].ToString()
                    : (item.ContainsKey("q") && item["q"] != null ? item["q"].ToString() : "");
                string mappedType = ImdbQidToMediaType(qidStr);
                if (string.IsNullOrEmpty(mappedType)) continue;

                int? yrInt = null;
                int yrParsed;
                if (item.ContainsKey("y") && item["y"] != null && int.TryParse(item["y"].ToString().Trim(), out yrParsed))
                {
                    yrInt = yrParsed;
                }

                string imgRaw = "";
                Dictionary<string, object> imgObj = item.ContainsKey("i") ? item["i"] as Dictionary<string, object> : null;
                if (imgObj != null && imgObj.ContainsKey("imageUrl") && imgObj["imageUrl"] != null)
                {
                    imgRaw = imgObj["imageUrl"].ToString();
                }
                string img = ResizeImdbImage(imgRaw, dataSaver);

                List<string> castList = new List<string>();
                string sRaw = item.ContainsKey("s") && item["s"] != null ? item["s"].ToString() : "";
                foreach (string actor in sRaw.Split(','))
                {
                    string trimmed = actor.Trim();
                    if (!string.IsNullOrEmpty(trimmed) && !castList.Contains(trimmed)) castList.Add(trimmed);
                    if (castList.Count >= 8) break;
                }

                Dictionary<string, object> cand = new Dictionary<string, object>();
                cand["tmdbId"] = "";
                cand["imdbId"] = iid;
                cand["title"] = item.ContainsKey("l") && item["l"] != null ? item["l"].ToString().Trim() : "";
                cand["releaseYear"] = yrInt;
                cand["mediaType"] = mappedType;
                cand["overview"] = "";
                cand["posterUrl"] = img;
                cand["backdropUrl"] = "";
                cand["genres"] = new List<string>();
                cand["cast"] = castList;
                cand["director"] = "";
                cand["communityRating"] = null;
                cand["providerName"] = "IMDb";

                bool typeOk = (reqKind == "all" || reqKind == "" || reqKind == "auto")
                    || ((reqKind == "tv" || reqKind == "series" || reqKind == "episode") && mappedType == "SERIES")
                    || ((reqKind == "game" || reqKind == "videogame") && mappedType == "GAME")
                    || (reqKind == "movie" && mappedType == "MOVIE");
                bool yrBonus = year.HasValue && yrInt.HasValue && yrInt.Value == year.Value;
                if (typeOk && yrBonus) preferred.Insert(0, cand);
                else if (typeOk) preferred.Add(cand);
                else secondary.Add(cand);
            }

            preferred.AddRange(secondary);
            if (preferred.Count > 10) preferred = preferred.GetRange(0, 10);
            return preferred;
        }

        private static List<string> ExtractImdbPeopleNames(object val)
        {
            List<string> names = new List<string>();
            if (val == null) return names;
            Dictionary<string, object> single = val as Dictionary<string, object>;
            if (single != null)
            {
                if (single.ContainsKey("name") && single["name"] != null)
                {
                    string n = DecodeHtmlEntities(single["name"].ToString().Trim());
                    if (!string.IsNullOrEmpty(n)) names.Add(n);
                }
                return names;
            }
            System.Collections.ArrayList arr = val as System.Collections.ArrayList;
            if (arr != null)
            {
                foreach (object o in arr)
                {
                    Dictionary<string, object> d = o as Dictionary<string, object>;
                    if (d != null && d.ContainsKey("name") && d["name"] != null)
                    {
                        string n = DecodeHtmlEntities(d["name"].ToString().Trim());
                        if (!string.IsNullOrEmpty(n) && !names.Contains(n)) names.Add(n);
                    }
                }
            }
            return names;
        }

        private Dictionary<string, object> FetchImdbTitlePageDetails(string imdbId, bool dataSaver)
        {
            string iid = (imdbId ?? "").Trim();
            if (!iid.StartsWith("tt", StringComparison.OrdinalIgnoreCase)) return null;
            string html = HttpGetTextSafe("https://www.imdb.com/title/" + Uri.EscapeDataString(iid) + "/");
            if (string.IsNullOrEmpty(html)) return null;

            Match m = Regex.Match(html, @"<script[^>]*type=[""']application/ld\+json[""'][^>]*>(.*?)</script>", RegexOptions.Singleline | RegexOptions.IgnoreCase);
            if (!m.Success) return null;
            Dictionary<string, object> ld = ParseJsonObject(m.Groups[1].Value.Trim());
            if (ld == null || ld.Count == 0) return null;

            string atType = ld.ContainsKey("@type") && ld["@type"] != null ? ld["@type"].ToString().ToLowerInvariant() : "";
            string mtype = "MOVIE";
            if (atType == "tvseries") mtype = "SERIES";
            else if (atType == "videogame") mtype = "GAME";
            else if (atType == "tvepisode") mtype = "EPISODE";

            List<string> genres = new List<string>();
            if (ld.ContainsKey("genre") && ld["genre"] != null)
            {
                if (ld["genre"] is string)
                {
                    string g = DecodeHtmlEntities(ld["genre"].ToString().Trim());
                    if (!string.IsNullOrEmpty(g)) genres.Add(g);
                }
                else if (ld["genre"] is System.Collections.ArrayList)
                {
                    foreach (object gObj in (System.Collections.ArrayList)ld["genre"])
                    {
                        string g = gObj != null ? DecodeHtmlEntities(gObj.ToString().Trim()) : "";
                        if (!string.IsNullOrEmpty(g) && !genres.Contains(g)) genres.Add(g);
                    }
                }
            }

            double? ratingVal = null;
            Dictionary<string, object> agg = ld.ContainsKey("aggregateRating") ? ld["aggregateRating"] as Dictionary<string, object> : null;
            if (agg != null && agg.ContainsKey("ratingValue") && agg["ratingValue"] != null)
            {
                double rv;
                if (double.TryParse(agg["ratingValue"].ToString(), System.Globalization.NumberStyles.Any, System.Globalization.CultureInfo.InvariantCulture, out rv))
                {
                    ratingVal = Math.Round(rv, 1);
                }
            }

            int? yr = null;
            string datePub = ld.ContainsKey("datePublished") && ld["datePublished"] != null ? ld["datePublished"].ToString() : "";
            int yOut;
            if (datePub.Length >= 4 && int.TryParse(datePub.Substring(0, 4), out yOut)) yr = yOut;

            object dirObj = ld.ContainsKey("director") ? ld["director"] : (ld.ContainsKey("creator") ? ld["creator"] : null);
            List<string> dirs = ExtractImdbPeopleNames(dirObj);
            List<string> cast = ExtractImdbPeopleNames(ld.ContainsKey("actor") ? ld["actor"] : null);
            if (cast.Count > 10) cast = cast.GetRange(0, 10);

            string rawLdImg = "";
            if (ld.ContainsKey("image") && ld["image"] != null)
            {
                Dictionary<string, object> ldImgDict = ld["image"] as Dictionary<string, object>;
                if (ldImgDict != null)
                {
                    if (ldImgDict.ContainsKey("url") && ldImgDict["url"] != null) rawLdImg = ldImgDict["url"].ToString();
                    else if (ldImgDict.ContainsKey("contentUrl") && ldImgDict["contentUrl"] != null) rawLdImg = ldImgDict["contentUrl"].ToString();
                }
                else
                {
                    rawLdImg = ld["image"].ToString();
                }
            }

            Dictionary<string, object> outMeta = new Dictionary<string, object>();
            outMeta["imdbId"] = iid;
            outMeta["tmdbId"] = "";
            outMeta["title"] = ld.ContainsKey("name") && ld["name"] != null ? DecodeHtmlEntities(ld["name"].ToString().Trim()) : "";
            outMeta["mediaType"] = mtype;
            outMeta["posterUrl"] = ResizeImdbImage(rawLdImg, dataSaver);
            outMeta["backdropUrl"] = "";
            outMeta["overview"] = ld.ContainsKey("description") && ld["description"] != null ? DecodeHtmlEntities(ld["description"].ToString().Trim()) : "";
            outMeta["releaseYear"] = yr;
            outMeta["communityRating"] = ratingVal;
            outMeta["contentRating"] = ld.ContainsKey("contentRating") && ld["contentRating"] != null
                ? NormalizeContentRating(DecodeHtmlEntities(ld["contentRating"].ToString()))
                : "";
            outMeta["genres"] = genres;
            outMeta["cast"] = cast;
            outMeta["director"] = dirs.Count > 0 ? dirs[0] : "";
            outMeta["providerName"] = "IMDb";
            return outMeta;
        }

        private static System.Collections.ArrayList FindImdbEpisodesArray(object node)
        {
            Dictionary<string, object> dict = node as Dictionary<string, object>;
            if (dict != null)
            {
                if (dict.ContainsKey("episodes"))
                {
                    Dictionary<string, object> epsObj = dict["episodes"] as Dictionary<string, object>;
                    if (epsObj != null && epsObj.ContainsKey("items"))
                    {
                        System.Collections.ArrayList arr = epsObj["items"] as System.Collections.ArrayList;
                        if (arr != null && arr.Count > 0) return arr;
                    }
                }
                foreach (KeyValuePair<string, object> kv in dict)
                {
                    System.Collections.ArrayList found = FindImdbEpisodesArray(kv.Value);
                    if (found != null) return found;
                }
                return null;
            }
            System.Collections.ArrayList list = node as System.Collections.ArrayList;
            if (list != null)
            {
                bool looksLikeEpisodes = false;
                if (list.Count > 0)
                {
                    Dictionary<string, object> first = list[0] as Dictionary<string, object>;
                    if (first != null && first.ContainsKey("episode") &&
                        (first.ContainsKey("titleText") || first.ContainsKey("plot") || first.ContainsKey("image") || first.ContainsKey("primaryImage")))
                    {
                        looksLikeEpisodes = true;
                    }
                }
                if (looksLikeEpisodes) return list;
                foreach (object child in list)
                {
                    System.Collections.ArrayList found = FindImdbEpisodesArray(child);
                    if (found != null) return found;
                }
            }
            return null;
        }

        private Dictionary<int, Dictionary<string, object>> FetchTvmazeSeasonEpisodes(string seriesImdbId, int season)
        {
            Dictionary<int, Dictionary<string, object>> outMap = new Dictionary<int, Dictionary<string, object>>();
            try
            {
                string iid = (seriesImdbId ?? "").Trim();
                if (!iid.StartsWith("tt", StringComparison.OrdinalIgnoreCase)) return outMap;
                string tvKey = "tvmaze:" + iid.ToLowerInvariant() + ":s" + season;
                lock (_syncLock)
                {
                    Dictionary<int, Dictionary<string, object>> cachedTv;
                    if (_seasonEpisodesCache.TryGetValue(tvKey, out cachedTv)) return cachedTv;
                }
                Dictionary<string, object> show = HttpGetJsonSafe("https://api.tvmaze.com/lookup/shows?imdb=" + Uri.EscapeDataString(iid));
                if (show == null || !show.ContainsKey("id") || show["id"] == null) return outMap;
                string showId = show["id"].ToString().Trim();
                if (string.IsNullOrEmpty(showId)) return outMap;

                object[] epArr = HttpGetJsonArraySafe("https://api.tvmaze.com/shows/" + Uri.EscapeDataString(showId) + "/episodes");
                if (epArr == null) return outMap;
                foreach (object epObj in epArr)
                {
                    Dictionary<string, object> epDict = epObj as Dictionary<string, object>;
                    if (epDict == null) continue;
                    int sNum = -1;
                    int eNum = -1;
                    if (!epDict.ContainsKey("season") || epDict["season"] == null || !int.TryParse(epDict["season"].ToString(), out sNum) || sNum != season) continue;
                    if (!epDict.ContainsKey("number") || epDict["number"] == null || !int.TryParse(epDict["number"].ToString(), out eNum)) continue;

                    string imgUrl = "";
                    Dictionary<string, object> imgObj = epDict.ContainsKey("image") ? epDict["image"] as Dictionary<string, object> : null;
                    if (imgObj != null)
                    {
                        if (imgObj.ContainsKey("original") && imgObj["original"] != null) imgUrl = imgObj["original"].ToString().Trim();
                        else if (imgObj.ContainsKey("medium") && imgObj["medium"] != null) imgUrl = imgObj["medium"].ToString().Trim();
                    }
                    if (imgUrl.StartsWith("http://", StringComparison.OrdinalIgnoreCase))
                    {
                        imgUrl = "https://" + imgUrl.Substring(7);
                    }
                    string summary = epDict.ContainsKey("summary") && epDict["summary"] != null
                        ? DecodeHtmlEntities(Regex.Replace(epDict["summary"].ToString(), "<[^>]+>", "").Trim())
                        : "";
                    string airdate = epDict.ContainsKey("airdate") && epDict["airdate"] != null ? epDict["airdate"].ToString() : "";
                    int? relYr = null;
                    int yOut;
                    if (airdate.Length >= 4 && int.TryParse(airdate.Substring(0, 4), out yOut)) relYr = yOut;

                    Dictionary<string, object> epOut = new Dictionary<string, object>();
                    epOut["title"] = epDict.ContainsKey("name") && epDict["name"] != null ? DecodeHtmlEntities(epDict["name"].ToString().Trim()) : "";
                    epOut["overview"] = summary;
                    epOut["backdropUrl"] = imgUrl;
                    epOut["imdbId"] = "";
                    epOut["communityRating"] = null;
                    epOut["releaseYear"] = relYr;
                    epOut["providerName"] = "TVmaze";
                    outMap[eNum] = epOut;
                }
                if (outMap.Count > 0)
                {
                    lock (_syncLock)
                    {
                        _seasonEpisodesCache[tvKey] = outMap;
                    }
                }
            }
            catch { }
            return outMap;
        }

        private Dictionary<int, Dictionary<string, object>> FetchImdbSeasonEpisodes(string seriesImdbId, int season)
        {
            string iid = (seriesImdbId ?? "").Trim();
            if (!iid.StartsWith("tt", StringComparison.OrdinalIgnoreCase) || season < 0)
            {
                return new Dictionary<int, Dictionary<string, object>>();
            }
            string ckey = iid.ToLowerInvariant() + ":s" + season;
            lock (_syncLock)
            {
                Dictionary<int, Dictionary<string, object>> cached;
                if (_seasonEpisodesCache.TryGetValue(ckey, out cached)) return cached;
            }

            Dictionary<int, Dictionary<string, object>> epMap = new Dictionary<int, Dictionary<string, object>>();
            string html = HttpGetTextSafe("https://www.imdb.com/title/" + Uri.EscapeDataString(iid) + "/episodes/?season=" + season);
            if (!string.IsNullOrEmpty(html))
            {
                Match mNext = Regex.Match(html, @"<script[^>]*id=[""']__NEXT_DATA__[""'][^>]*>(.*?)</script>", RegexOptions.Singleline | RegexOptions.IgnoreCase);
                if (mNext.Success)
                {
                    try
                    {
                        Dictionary<string, object> data = ParseJsonObject(mNext.Groups[1].Value.Trim());
                        Dictionary<string, object> props = data != null && data.ContainsKey("props") ? data["props"] as Dictionary<string, object> : null;
                        Dictionary<string, object> pageProps = props != null && props.ContainsKey("pageProps") ? props["pageProps"] as Dictionary<string, object> : null;
                        Dictionary<string, object> contentData = pageProps != null && pageProps.ContainsKey("contentData") ? pageProps["contentData"] as Dictionary<string, object> : null;
                        Dictionary<string, object> section = contentData != null && contentData.ContainsKey("section") ? contentData["section"] as Dictionary<string, object> : null;
                        Dictionary<string, object> episodes = section != null && section.ContainsKey("episodes") ? section["episodes"] as Dictionary<string, object> : null;
                        System.Collections.ArrayList items = episodes != null && episodes.ContainsKey("items") ? episodes["items"] as System.Collections.ArrayList : null;
                        if (items == null && data != null)
                        {
                            items = FindImdbEpisodesArray(data);
                        }

                        if (items != null)
                        {
                            foreach (object itemObj in items)
                            {
                                Dictionary<string, object> epItem = itemObj as Dictionary<string, object>;
                                if (epItem == null || !epItem.ContainsKey("episode") || epItem["episode"] == null) continue;
                                int epNum;
                                if (!int.TryParse(epItem["episode"].ToString().Trim(), out epNum)) continue;

                                double? voteVal = null;
                                Dictionary<string, object> agg = epItem.ContainsKey("aggregateRating") ? epItem["aggregateRating"] as Dictionary<string, object> : null;
                                if (agg != null && agg.ContainsKey("voteAverage") && agg["voteAverage"] != null)
                                {
                                    double vr;
                                    if (double.TryParse(agg["voteAverage"].ToString(), System.Globalization.NumberStyles.Any, System.Globalization.CultureInfo.InvariantCulture, out vr))
                                    {
                                        voteVal = Math.Round(vr, 1);
                                    }
                                }
                                else if (epItem.ContainsKey("aggregateRating") && epItem["aggregateRating"] != null && !(epItem["aggregateRating"] is Dictionary<string, object>))
                                {
                                    double vr;
                                    if (double.TryParse(epItem["aggregateRating"].ToString(), System.Globalization.NumberStyles.Any, System.Globalization.CultureInfo.InvariantCulture, out vr) && vr > 0)
                                    {
                                        voteVal = Math.Round(vr, 1);
                                    }
                                }

                                string epImdbId = epItem.ContainsKey("id") && epItem["id"] != null ? epItem["id"].ToString().Trim() : "";
                                string imgUrl = "";
                                Dictionary<string, object> imgObj = epItem.ContainsKey("image") ? epItem["image"] as Dictionary<string, object> : null;
                                if (imgObj == null && epItem.ContainsKey("primaryImage")) imgObj = epItem["primaryImage"] as Dictionary<string, object>;
                                if (imgObj != null && imgObj.ContainsKey("url") && imgObj["url"] != null)
                                {
                                    imgUrl = ResizeImdbImage(imgObj["url"].ToString(), false);
                                }

                                int? relYr = null;
                                if (epItem.ContainsKey("releaseYear") && epItem["releaseYear"] != null)
                                {
                                    Dictionary<string, object> ryDict = epItem["releaseYear"] as Dictionary<string, object>;
                                    if (ryDict != null && ryDict.ContainsKey("year") && ryDict["year"] != null)
                                    {
                                        int ry;
                                        if (int.TryParse(ryDict["year"].ToString(), out ry)) relYr = ry;
                                    }
                                    else
                                    {
                                        int ry;
                                        if (int.TryParse(epItem["releaseYear"].ToString(), out ry)) relYr = ry;
                                    }
                                }

                                Dictionary<string, object> epOut = new Dictionary<string, object>();
                                epOut["title"] = epItem.ContainsKey("titleText") && epItem["titleText"] != null ? DecodeHtmlEntities(epItem["titleText"].ToString().Trim()) : "";
                                epOut["overview"] = epItem.ContainsKey("plot") && epItem["plot"] != null ? DecodeHtmlEntities(epItem["plot"].ToString().Trim()) : "";
                                epOut["backdropUrl"] = imgUrl;
                                epOut["imdbId"] = epImdbId;
                                epOut["communityRating"] = voteVal;
                                epOut["releaseYear"] = relYr;
                                epOut["providerName"] = "IMDb";
                                epMap[epNum] = epOut;
                            }
                        }
                    }
                    catch { }
                }
            }

            bool anyMissingImage = epMap.Count == 0;
            if (!anyMissingImage)
            {
                foreach (KeyValuePair<int, Dictionary<string, object>> kv in epMap)
                {
                    string bu = kv.Value.ContainsKey("backdropUrl") && kv.Value["backdropUrl"] != null ? kv.Value["backdropUrl"].ToString() : "";
                    if (string.IsNullOrEmpty(bu)) { anyMissingImage = true; break; }
                }
            }
            if (anyMissingImage)
            {
                Dictionary<int, Dictionary<string, object>> tvMap = FetchTvmazeSeasonEpisodes(iid, season);
                foreach (KeyValuePair<int, Dictionary<string, object>> kv in tvMap)
                {
                    if (!epMap.ContainsKey(kv.Key))
                    {
                        epMap[kv.Key] = kv.Value;
                    }
                    else
                    {
                        epMap[kv.Key] = MergeMetaFields(epMap[kv.Key], kv.Value);
                    }
                }
                int fallbackCount = 0;
                List<int> epKeys = new List<int>(epMap.Keys);
                foreach (int ek in epKeys)
                {
                    if (fallbackCount >= 4) break;
                    Dictionary<string, object> ev = epMap[ek];
                    string bu = ev.ContainsKey("backdropUrl") && ev["backdropUrl"] != null ? ev["backdropUrl"].ToString() : "";
                    string eIid = ev.ContainsKey("imdbId") && ev["imdbId"] != null ? ev["imdbId"].ToString() : "";
                    if (string.IsNullOrEmpty(bu) && eIid.StartsWith("tt", StringComparison.OrdinalIgnoreCase))
                    {
                        fallbackCount++;
                        Dictionary<string, object> epPage = FetchImdbTitlePageDetails(eIid, false);
                        if (epPage != null && epPage.ContainsKey("posterUrl") && epPage["posterUrl"] != null)
                        {
                            string pUrl = epPage["posterUrl"].ToString().Trim();
                            if (!string.IsNullOrEmpty(pUrl)) ev["backdropUrl"] = pUrl;
                        }
                    }
                }
            }

            if (epMap.Count > 0)
            {
                lock (_syncLock)
                {
                    _seasonEpisodesCache[ckey] = epMap;
                }
            }
            return epMap;
        }

        private Dictionary<string, object> FetchTmdbEpisodeDetails(string tmdbKey, string tvId, int season, int episode, bool dataSaver)
        {
            Dictionary<string, object> details = HttpGetJsonSafe(
                "https://api.themoviedb.org/3/tv/" + Uri.EscapeDataString(tvId) +
                "/season/" + season + "/episode/" + episode + "?api_key=" + Uri.EscapeDataString(tmdbKey)
            );
            if (details == null || !details.ContainsKey("name") || details["name"] == null) return null;
            string epName = details["name"].ToString().Trim();
            if (string.IsNullOrEmpty(epName)) return null;

            string stillSize = dataSaver ? "w500" : "w780";
            string stillPath = details.ContainsKey("still_path") && details["still_path"] != null ? details["still_path"].ToString() : "";
            string airDate = details.ContainsKey("air_date") && details["air_date"] != null ? details["air_date"].ToString() : "";
            int? yr = null;
            int yOut;
            if (airDate.Length >= 4 && int.TryParse(airDate.Substring(0, 4), out yOut)) yr = yOut;
            double? rate = null;
            if (details.ContainsKey("vote_average") && details["vote_average"] != null)
            {
                double rv = Convert.ToDouble(details["vote_average"]);
                if (rv > 0) rate = Math.Round(rv, 1);
            }
            return new Dictionary<string, object>
            {
                { "title", epName },
                { "overview", details.ContainsKey("overview") && details["overview"] != null ? details["overview"].ToString().Trim() : "" },
                { "backdropUrl", !string.IsNullOrEmpty(stillPath) ? ("https://image.tmdb.org/t/p/" + stillSize + stillPath) : "" },
                { "releaseYear", yr },
                { "communityRating", rate },
                { "providerName", "TMDb" }
            };
        }

        private Dictionary<string, object> LookupOmdbEpisode(string omdbKey, string seriesTitle, string seriesImdbId, int season, int episode)
        {
            string baseQ = (!string.IsNullOrEmpty(seriesImdbId) && seriesImdbId.StartsWith("tt", StringComparison.OrdinalIgnoreCase))
                ? ("i=" + Uri.EscapeDataString(seriesImdbId))
                : ("t=" + Uri.EscapeDataString(seriesTitle));
            Dictionary<string, object> res = HttpGetJsonSafe(
                "https://www.omdbapi.com/?apikey=" + Uri.EscapeDataString(omdbKey) + "&" + baseQ + "&Season=" + season + "&Episode=" + episode + "&plot=full"
            );
            Dictionary<string, object> parsed = BuildOmdbMeta(res);
            if (parsed != null && parsed.ContainsKey("title") && !string.IsNullOrEmpty(Convert.ToString(parsed["title"])))
            {
                parsed["mediaType"] = "EPISODE";
                return parsed;
            }
            return null;
        }

        private static Dictionary<string, object> MergeMetaFields(Dictionary<string, object> primary, Dictionary<string, object> secondary)
        {
            if (primary == null) return secondary;
            if (secondary == null) return primary;
            Dictionary<string, object> merged = new Dictionary<string, object>(primary);
            string[] keys = new string[] { "posterUrl", "backdropUrl", "overview", "director", "imdbId", "tmdbId", "releaseYear", "communityRating", "contentRating", "title" };
            foreach (string k in keys)
            {
                bool missing = !merged.ContainsKey(k) || merged[k] == null || string.IsNullOrEmpty(merged[k].ToString().Trim());
                if (missing && secondary.ContainsKey(k) && secondary[k] != null && !string.IsNullOrEmpty(secondary[k].ToString().Trim()))
                {
                    merged[k] = secondary[k];
                }
            }
            List<string> rc = merged.ContainsKey("cast") ? merged["cast"] as List<string> : null;
            if ((rc == null || rc.Count == 0) && secondary.ContainsKey("cast")) merged["cast"] = secondary["cast"];
            List<string> rg = merged.ContainsKey("genres") ? merged["genres"] as List<string> : null;
            if ((rg == null || rg.Count == 0) && secondary.ContainsKey("genres")) merged["genres"] = secondary["genres"];
            return merged;
        }

        private Dictionary<string, object> LookupPrivateMetadata(string title, int? year, bool isSeries, bool dataSaver, out bool providerConfigured)
        {
            return LookupPrivateMetadata(title, year, isSeries ? "tv" : "movie", dataSaver, out providerConfigured, "", "", null, null);
        }

        private Dictionary<string, object> LookupPrivateMetadata(
            string title,
            int? year,
            string mediaKind,
            bool dataSaver,
            out bool providerConfigured,
            string tmdbId,
            string imdbId,
            int? season,
            int? episode)
        {
            string tmdbKey;
            string omdbKey;
            LoadPrivateMetadataKeys(out tmdbKey, out omdbKey);
            providerConfigured = true;

            string cleanTitle = (title ?? "").Trim();
            string cleanTmdb = (tmdbId ?? "").Trim();
            string cleanImdb = (imdbId ?? "").Trim();
            if (string.IsNullOrEmpty(cleanTitle) && string.IsNullOrEmpty(cleanTmdb) && string.IsNullOrEmpty(cleanImdb))
            {
                return null;
            }

            string mlower = (mediaKind ?? "movie").Trim().ToLowerInvariant();
            bool isGame = (mlower == "game" || mlower == "videogame");
            bool isSeries = (!isGame) && (mlower == "tv" || mlower == "series" || mlower == "episode" || season.HasValue);
            string kindTag = isGame ? "gm" : (isSeries ? "tv" : "mv");

            string cacheKey = kindTag + ":" + cleanTitle.ToLowerInvariant() + ":" +
                (year.HasValue ? year.Value.ToString() : "") + ":" + cleanTmdb + ":" + cleanImdb +
                ":s" + (season.HasValue ? season.Value.ToString() : "") +
                ":e" + (episode.HasValue ? episode.Value.ToString() : "") +
                ":" + (dataSaver ? "1" : "0");
            lock (_syncLock)
            {
                Dictionary<string, object> cached;
                if (_metadataCache.TryGetValue(cacheKey, out cached)) return cached;
            }

            Dictionary<string, object> result = null;
            if (!string.IsNullOrEmpty(cleanTmdb) && !string.IsNullOrEmpty(tmdbKey) && !isGame)
            {
                result = LookupTmdbById(tmdbKey, cleanTmdb, isSeries, dataSaver);
                if (result == null) result = LookupTmdbById(tmdbKey, cleanTmdb, !isSeries, dataSaver);
            }
            else if (!string.IsNullOrEmpty(cleanImdb))
            {
                if (!string.IsNullOrEmpty(tmdbKey) && !isGame)
                {
                    Dictionary<string, object> findRes = HttpGetJsonSafe(
                        "https://api.themoviedb.org/3/find/" + Uri.EscapeDataString(cleanImdb) +
                        "?api_key=" + Uri.EscapeDataString(tmdbKey) + "&external_source=imdb_id"
                    );
                    System.Collections.ArrayList mvHits = findRes != null && findRes.ContainsKey("movie_results") ? findRes["movie_results"] as System.Collections.ArrayList : null;
                    System.Collections.ArrayList tvHits = findRes != null && findRes.ContainsKey("tv_results") ? findRes["tv_results"] as System.Collections.ArrayList : null;
                    if (mvHits != null && mvHits.Count > 0 && !(isSeries && tvHits != null && tvHits.Count > 0))
                    {
                        Dictionary<string, object> m0 = mvHits[0] as Dictionary<string, object>;
                        if (m0 != null && m0.ContainsKey("id"))
                        {
                            result = FetchTmdbDetails(tmdbKey, "movie", Convert.ToString(m0["id"]), dataSaver);
                        }
                    }
                    else if (tvHits != null && tvHits.Count > 0)
                    {
                        Dictionary<string, object> t0 = tvHits[0] as Dictionary<string, object>;
                        if (t0 != null && t0.ContainsKey("id"))
                        {
                            result = FetchTmdbDetails(tmdbKey, "tv", Convert.ToString(t0["id"]), dataSaver);
                        }
                    }
                }
                if (!string.IsNullOrEmpty(omdbKey) && (result == null || !result.ContainsKey("overview") || string.IsNullOrEmpty(Convert.ToString(result["overview"]))))
                {
                    result = MergeMetaFields(result, LookupOmdbById(omdbKey, cleanImdb));
                }
                if (result == null || !result.ContainsKey("posterUrl") || string.IsNullOrEmpty(Convert.ToString(result["posterUrl"])) ||
                    !result.ContainsKey("overview") || string.IsNullOrEmpty(Convert.ToString(result["overview"])))
                {
                    result = MergeMetaFields(result, FetchImdbTitlePageDetails(cleanImdb, dataSaver));
                }
            }

            if (result == null && !string.IsNullOrEmpty(cleanTitle))
            {
                if (isGame)
                {
                    List<Dictionary<string, object>> imdbGames = SearchImdbSuggestions(cleanTitle, "game", year, dataSaver);
                    if (imdbGames.Count > 0)
                    {
                        Dictionary<string, object> firstG = imdbGames[0];
                        Dictionary<string, object> detailG = FetchImdbTitlePageDetails(Convert.ToString(firstG["imdbId"]), dataSaver);
                        result = MergeMetaFields(detailG, firstG);
                    }
                    if (!string.IsNullOrEmpty(omdbKey) && (result == null || !result.ContainsKey("overview") || string.IsNullOrEmpty(Convert.ToString(result["overview"]))))
                    {
                        result = MergeMetaFields(result, LookupOmdbMetadata(omdbKey, cleanTitle, year, "game"));
                    }
                }
                else
                {
                    if (!string.IsNullOrEmpty(tmdbKey))
                    {
                        result = LookupTmdbMetadata(tmdbKey, cleanTitle, year, isSeries, dataSaver);
                    }
                    if (!string.IsNullOrEmpty(omdbKey) && (result == null || !result.ContainsKey("posterUrl") || string.IsNullOrEmpty(Convert.ToString(result["posterUrl"])) ||
                        !result.ContainsKey("overview") || string.IsNullOrEmpty(Convert.ToString(result["overview"]))))
                    {
                        result = MergeMetaFields(result, LookupOmdbMetadata(omdbKey, cleanTitle, year, isSeries ? "series" : "movie"));
                    }
                    if (result == null || !result.ContainsKey("posterUrl") || string.IsNullOrEmpty(Convert.ToString(result["posterUrl"])) ||
                        !result.ContainsKey("imdbId") || string.IsNullOrEmpty(Convert.ToString(result["imdbId"])))
                    {
                        List<Dictionary<string, object>> imdbHits = SearchImdbSuggestions(cleanTitle, isSeries ? "tv" : "movie", year, dataSaver);
                        if (imdbHits.Count > 0)
                        {
                            Dictionary<string, object> bestHit = imdbHits[0];
                            if (result == null)
                            {
                                Dictionary<string, object> detail = FetchImdbTitlePageDetails(Convert.ToString(bestHit["imdbId"]), dataSaver);
                                result = MergeMetaFields(detail, bestHit);
                            }
                            else
                            {
                                result = MergeMetaFields(result, bestHit);
                            }
                        }
                    }
                }
            }

            if (result != null && season.HasValue && episode.HasValue)
            {
                Dictionary<string, object> epDetail = null;
                string seriesPoster = result.ContainsKey("posterUrl") ? Convert.ToString(result["posterUrl"] ?? "") : "";
                string seriesOverview = result.ContainsKey("overview") ? Convert.ToString(result["overview"] ?? "") : "";
                string seriesImdb = result.ContainsKey("imdbId") ? Convert.ToString(result["imdbId"] ?? "") : "";
                string seriesTmdb = result.ContainsKey("tmdbId") ? Convert.ToString(result["tmdbId"] ?? "") : "";

                if (string.IsNullOrEmpty(seriesImdb) && !string.IsNullOrEmpty(cleanTitle))
                {
                    List<Dictionary<string, object>> imdbShowHits = SearchImdbSuggestions(cleanTitle, "tv", year, dataSaver);
                    if (imdbShowHits.Count > 0)
                    {
                        seriesImdb = Convert.ToString(imdbShowHits[0]["imdbId"] ?? "");
                        if (string.IsNullOrEmpty(seriesPoster) && imdbShowHits[0].ContainsKey("posterUrl"))
                        {
                            seriesPoster = Convert.ToString(imdbShowHits[0]["posterUrl"] ?? "");
                        }
                    }
                }

                if (!string.IsNullOrEmpty(seriesImdb))
                {
                    Dictionary<int, Dictionary<string, object>> epMap = FetchImdbSeasonEpisodes(seriesImdb, season.Value);
                    if (epMap.ContainsKey(episode.Value))
                    {
                        epDetail = new Dictionary<string, object>(epMap[episode.Value]);
                    }
                }
                if (epDetail == null || !epDetail.ContainsKey("backdropUrl") || string.IsNullOrEmpty(Convert.ToString(epDetail["backdropUrl"] ?? "")))
                {
                    if (!string.IsNullOrEmpty(tmdbKey) && !string.IsNullOrEmpty(seriesTmdb))
                    {
                        epDetail = MergeMetaFields(epDetail, FetchTmdbEpisodeDetails(tmdbKey, seriesTmdb, season.Value, episode.Value, dataSaver));
                    }
                }
                if (epDetail == null || !epDetail.ContainsKey("title") || string.IsNullOrEmpty(Convert.ToString(epDetail["title"] ?? "")) ||
                    (!epDetail.ContainsKey("backdropUrl") || string.IsNullOrEmpty(Convert.ToString(epDetail["backdropUrl"] ?? ""))))
                {
                    if (!string.IsNullOrEmpty(omdbKey))
                    {
                        string baseTitle = !string.IsNullOrEmpty(cleanTitle) ? cleanTitle : (result.ContainsKey("title") ? Convert.ToString(result["title"] ?? "") : "");
                        epDetail = MergeMetaFields(epDetail, LookupOmdbEpisode(omdbKey, baseTitle, seriesImdb, season.Value, episode.Value));
                    }
                }

                Dictionary<string, object> outEp = new Dictionary<string, object>(result);
                outEp["seriesPosterUrl"] = seriesPoster;
                outEp["seriesOverview"] = seriesOverview;
                outEp["mediaType"] = "EPISODE";
                // Clear series-level backdropUrl so the show's backdrop never leaks onto episodes
                outEp["backdropUrl"] = "";
                if (epDetail != null)
                {
                    if (epDetail.ContainsKey("title") && !string.IsNullOrEmpty(Convert.ToString(epDetail["title"]))) outEp["title"] = epDetail["title"];
                    if (epDetail.ContainsKey("overview") && !string.IsNullOrEmpty(Convert.ToString(epDetail["overview"]))) outEp["overview"] = epDetail["overview"];
                    string epBackdrop = epDetail.ContainsKey("backdropUrl") ? Convert.ToString(epDetail["backdropUrl"] ?? "").Trim() : "";
                    if (string.IsNullOrEmpty(epBackdrop) && epDetail.ContainsKey("posterUrl"))
                    {
                        string candEpPoster = Convert.ToString(epDetail["posterUrl"] ?? "").Trim();
                        if (!string.IsNullOrEmpty(candEpPoster) && !string.Equals(candEpPoster, seriesPoster, StringComparison.OrdinalIgnoreCase))
                        {
                            epBackdrop = candEpPoster;
                        }
                    }
                    if (!string.IsNullOrEmpty(epBackdrop) && !string.Equals(epBackdrop, seriesPoster, StringComparison.OrdinalIgnoreCase))
                    {
                        outEp["backdropUrl"] = epBackdrop;
                    }
                    if (epDetail.ContainsKey("imdbId") && !string.IsNullOrEmpty(Convert.ToString(epDetail["imdbId"]))) outEp["imdbId"] = epDetail["imdbId"];
                    if (epDetail.ContainsKey("communityRating") && epDetail["communityRating"] != null) outEp["communityRating"] = epDetail["communityRating"];
                    if (epDetail.ContainsKey("releaseYear") && epDetail["releaseYear"] != null) outEp["releaseYear"] = epDetail["releaseYear"];
                    if (epDetail.ContainsKey("providerName") && !string.IsNullOrEmpty(Convert.ToString(epDetail["providerName"]))) outEp["providerName"] = epDetail["providerName"];
                }
                result = outEp;
            }

            lock (_syncLock)
            {
                _metadataCache[cacheKey] = result;
            }
            return result;
        }

        private Dictionary<string, object> LookupTmdbById(string apiKey, string tmdbId, bool isSeries, bool dataSaver)
        {
            return FetchTmdbDetails(apiKey, isSeries ? "tv" : "movie", tmdbId, dataSaver);
        }

        private static string ExtractTmdbContentRating(Dictionary<string, object> details, string kind)
        {
            if (details == null) return "";
            if (kind == "tv")
            {
                Dictionary<string, object> crWrap = details.ContainsKey("content_ratings") ? details["content_ratings"] as Dictionary<string, object> : null;
                System.Collections.ArrayList crList = crWrap != null && crWrap.ContainsKey("results") ? crWrap["results"] as System.Collections.ArrayList : null;
                if (crList != null)
                {
                    string fallbackCert = "";
                    foreach (object rObj in crList)
                    {
                        Dictionary<string, object> rd = rObj as Dictionary<string, object>;
                        if (rd == null) continue;
                        string iso = rd.ContainsKey("iso_3166_1") && rd["iso_3166_1"] != null ? rd["iso_3166_1"].ToString().ToUpperInvariant() : "";
                        string ratingRaw = rd.ContainsKey("rating") && rd["rating"] != null ? rd["rating"].ToString() : "";
                        string norm = NormalizeContentRating(ratingRaw);
                        if (string.IsNullOrEmpty(norm)) continue;
                        if (iso == "US") return norm;
                        if (string.IsNullOrEmpty(fallbackCert)) fallbackCert = norm;
                    }
                    if (!string.IsNullOrEmpty(fallbackCert)) return fallbackCert;
                }
            }
            else
            {
                Dictionary<string, object> rdWrap = details.ContainsKey("release_dates") ? details["release_dates"] as Dictionary<string, object> : null;
                System.Collections.ArrayList rdList = rdWrap != null && rdWrap.ContainsKey("results") ? rdWrap["results"] as System.Collections.ArrayList : null;
                if (rdList != null)
                {
                    string fallbackCert = "";
                    foreach (object rObj in rdList)
                    {
                        Dictionary<string, object> rd = rObj as Dictionary<string, object>;
                        if (rd == null) continue;
                        string iso = rd.ContainsKey("iso_3166_1") && rd["iso_3166_1"] != null ? rd["iso_3166_1"].ToString().ToUpperInvariant() : "";
                        System.Collections.ArrayList rels = rd.ContainsKey("release_dates") ? rd["release_dates"] as System.Collections.ArrayList : null;
                        if (rels == null) continue;
                        foreach (object relObj in rels)
                        {
                            Dictionary<string, object> relDict = relObj as Dictionary<string, object>;
                            if (relDict == null) continue;
                            string cert = relDict.ContainsKey("certification") && relDict["certification"] != null ? relDict["certification"].ToString() : "";
                            string norm = NormalizeContentRating(cert);
                            if (string.IsNullOrEmpty(norm)) continue;
                            if (iso == "US") return norm;
                            if (string.IsNullOrEmpty(fallbackCert)) fallbackCert = norm;
                        }
                    }
                    if (!string.IsNullOrEmpty(fallbackCert)) return fallbackCert;
                }
            }
            return "";
        }

        private Dictionary<string, object> FetchTmdbDetails(string apiKey, string kind, string hitId, bool dataSaver)
        {
            Dictionary<string, object> details = HttpGetJsonSafe(
                "https://api.themoviedb.org/3/" + kind + "/" + Uri.EscapeDataString(hitId) +
                "?api_key=" + Uri.EscapeDataString(apiKey) + "&append_to_response=credits,external_ids,release_dates,content_ratings"
            );
            if (details == null || details.Count == 0 || !details.ContainsKey("id")) return null;

            string pSize = dataSaver ? "w342" : "w500";
            string bSize = dataSaver ? "w500" : "w780";
            string posterPath = details.ContainsKey("poster_path") && details["poster_path"] != null ? details["poster_path"].ToString() : "";
            string backdropPath = details.ContainsKey("backdrop_path") && details["backdrop_path"] != null ? details["backdrop_path"].ToString() : "";
            string dateStr = details.ContainsKey("release_date") && details["release_date"] != null ? details["release_date"].ToString() : "";
            if (string.IsNullOrEmpty(dateStr) && details.ContainsKey("first_air_date") && details["first_air_date"] != null)
            {
                dateStr = details["first_air_date"].ToString();
            }

            int? releaseYear = null;
            int parsedYear;
            if (dateStr.Length >= 4 && int.TryParse(dateStr.Substring(0, 4), out parsedYear)) releaseYear = parsedYear;

            double? rating = null;
            if (details.ContainsKey("vote_average") && details["vote_average"] != null)
            {
                double val = Convert.ToDouble(details["vote_average"]);
                if (val > 0) rating = Math.Round(val, 1);
            }

            List<string> genres = new List<string>();
            System.Collections.ArrayList rawGenres = details.ContainsKey("genres") ? details["genres"] as System.Collections.ArrayList : null;
            if (rawGenres != null)
            {
                foreach (object gObj in rawGenres)
                {
                    Dictionary<string, object> gd = gObj as Dictionary<string, object>;
                    if (gd != null && gd.ContainsKey("name") && gd["name"] != null)
                    {
                        string gn = gd["name"].ToString().Trim();
                        if (!string.IsNullOrEmpty(gn)) genres.Add(gn);
                    }
                }
            }

            List<string> cast = new List<string>();
            string director = "";
            Dictionary<string, object> credits = details.ContainsKey("credits") ? details["credits"] as Dictionary<string, object> : null;
            if (credits != null)
            {
                System.Collections.ArrayList rawCast = credits.ContainsKey("cast") ? credits["cast"] as System.Collections.ArrayList : null;
                if (rawCast != null)
                {
                    foreach (object cObj in rawCast)
                    {
                        Dictionary<string, object> cd = cObj as Dictionary<string, object>;
                        if (cd != null && cd.ContainsKey("name") && cd["name"] != null)
                        {
                            string cn = cd["name"].ToString().Trim();
                            if (!string.IsNullOrEmpty(cn) && !cast.Contains(cn)) cast.Add(cn);
                            if (cast.Count >= 10) break;
                        }
                    }
                }
                System.Collections.ArrayList rawCrew = credits.ContainsKey("crew") ? credits["crew"] as System.Collections.ArrayList : null;
                if (rawCrew != null)
                {
                    foreach (object crObj in rawCrew)
                    {
                        Dictionary<string, object> crd = crObj as Dictionary<string, object>;
                        if (crd != null && crd.ContainsKey("job") && string.Equals(Convert.ToString(crd["job"]), "Director", StringComparison.OrdinalIgnoreCase))
                        {
                            director = crd.ContainsKey("name") ? Convert.ToString(crd["name"] ?? "").Trim() : "";
                            break;
                        }
                    }
                }
            }
            if (string.IsNullOrEmpty(director) && details.ContainsKey("created_by"))
            {
                System.Collections.ArrayList created = details["created_by"] as System.Collections.ArrayList;
                if (created != null && created.Count > 0)
                {
                    Dictionary<string, object> c0 = created[0] as Dictionary<string, object>;
                    if (c0 != null && c0.ContainsKey("name") && c0["name"] != null) director = c0["name"].ToString().Trim();
                }
            }

            string imdbId = "";
            Dictionary<string, object> extIds = details.ContainsKey("external_ids") ? details["external_ids"] as Dictionary<string, object> : null;
            if (extIds != null && extIds.ContainsKey("imdb_id") && extIds["imdb_id"] != null)
            {
                imdbId = extIds["imdb_id"].ToString().Trim();
            }

            string resolvedTitle = "";
            if (details.ContainsKey("title") && details["title"] != null) resolvedTitle = details["title"].ToString().Trim();
            if (string.IsNullOrEmpty(resolvedTitle) && details.ContainsKey("name") && details["name"] != null) resolvedTitle = details["name"].ToString().Trim();

            Dictionary<string, object> outMeta = new Dictionary<string, object>();
            outMeta["tmdbId"] = Convert.ToString(details["id"] ?? hitId);
            outMeta["title"] = resolvedTitle;
            outMeta["mediaType"] = kind == "tv" ? "SERIES" : "MOVIE";
            outMeta["posterUrl"] = !string.IsNullOrEmpty(posterPath) ? "https://image.tmdb.org/t/p/" + pSize + posterPath : "";
            outMeta["backdropUrl"] = !string.IsNullOrEmpty(backdropPath) ? "https://image.tmdb.org/t/p/" + bSize + backdropPath : "";
            outMeta["overview"] = details.ContainsKey("overview") && details["overview"] != null ? details["overview"].ToString().Trim() : "";
            outMeta["releaseYear"] = releaseYear;
            outMeta["communityRating"] = rating;
            outMeta["contentRating"] = ExtractTmdbContentRating(details, kind);
            outMeta["genres"] = genres;
            outMeta["cast"] = cast;
            outMeta["director"] = director;
            outMeta["imdbId"] = imdbId;
            outMeta["providerName"] = "TMDb";
            return outMeta;
        }

        private Dictionary<string, object> LookupTmdbMetadata(string apiKey, string title, int? year, bool isSeries, bool dataSaver)
        {
            string ep = isSeries ? "search/tv" : "search/movie";
            string yq = year.HasValue ? (isSeries ? "&first_air_date_year=" : "&year=") + year.Value : "";
            Dictionary<string, object> searchRes = HttpGetJsonSafe(
                "https://api.themoviedb.org/3/" + ep + "?api_key=" + Uri.EscapeDataString(apiKey) + "&query=" + Uri.EscapeDataString(title) + yq + "&include_adult=false"
            );
            System.Collections.ArrayList hits = searchRes != null && searchRes.ContainsKey("results") ? searchRes["results"] as System.Collections.ArrayList : null;
            string kind = isSeries ? "tv" : "movie";

            if ((hits == null || hits.Count == 0) && year.HasValue)
            {
                searchRes = HttpGetJsonSafe(
                    "https://api.themoviedb.org/3/" + ep + "?api_key=" + Uri.EscapeDataString(apiKey) + "&query=" + Uri.EscapeDataString(title) + "&include_adult=false"
                );
                hits = searchRes != null && searchRes.ContainsKey("results") ? searchRes["results"] as System.Collections.ArrayList : null;
            }
            if (hits == null || hits.Count == 0)
            {
                Dictionary<string, object> multi = HttpGetJsonSafe(
                    "https://api.themoviedb.org/3/search/multi?api_key=" + Uri.EscapeDataString(apiKey) + "&query=" + Uri.EscapeDataString(title) + "&include_adult=false"
                );
                System.Collections.ArrayList mhits = multi != null && multi.ContainsKey("results") ? multi["results"] as System.Collections.ArrayList : null;
                if (mhits != null)
                {
                    foreach (object mObj in mhits)
                    {
                        Dictionary<string, object> cand = mObj as Dictionary<string, object>;
                        if (cand != null && cand.ContainsKey("media_type"))
                        {
                            string mt = Convert.ToString(cand["media_type"]);
                            if (mt == "movie" || mt == "tv")
                            {
                                hits = new System.Collections.ArrayList();
                                hits.Add(cand);
                                kind = mt;
                                break;
                            }
                        }
                    }
                }
            }

            if (hits == null || hits.Count == 0) return null;
            Dictionary<string, object> firstHit = hits[0] as Dictionary<string, object>;
            if (firstHit == null || !firstHit.ContainsKey("id")) return null;
            string hitId = Convert.ToString(firstHit["id"]);
            return FetchTmdbDetails(apiKey, kind, hitId, dataSaver);
        }

        private Dictionary<string, object> BuildOmdbMeta(Dictionary<string, object> res)
        {
            string okFlag = res != null && res.ContainsKey("Response") && res["Response"] != null ? res["Response"].ToString() : "";
            if (res == null || !string.Equals(okFlag, "True", StringComparison.OrdinalIgnoreCase)) return null;

            string poster = CleanOmdbStr(res, "Poster");
            if (poster.StartsWith("http://", StringComparison.OrdinalIgnoreCase)) poster = "https://" + poster.Substring(7);
            string yearStr = CleanOmdbStr(res, "Year");
            int? yr = null;
            int yParsed;
            if (yearStr.Length >= 4 && int.TryParse(yearStr.Substring(0, 4), out yParsed)) yr = yParsed;
            double? rating = null;
            double rParsed;
            if (double.TryParse(CleanOmdbStr(res, "imdbRating"), System.Globalization.NumberStyles.Any, System.Globalization.CultureInfo.InvariantCulture, out rParsed)) rating = rParsed;

            List<string> genres = new List<string>();
            foreach (string g in CleanOmdbStr(res, "Genre").Split(','))
            {
                string gt = g.Trim();
                if (!string.IsNullOrEmpty(gt)) genres.Add(gt);
            }
            List<string> cast = new List<string>();
            foreach (string a in CleanOmdbStr(res, "Actors").Split(','))
            {
                string at = a.Trim();
                if (!string.IsNullOrEmpty(at)) cast.Add(at);
                if (cast.Count >= 10) break;
            }
            string rawType = CleanOmdbStr(res, "Type").ToLowerInvariant();
            string mappedOmdbType = rawType == "series" ? "SERIES" : (rawType == "game" ? "GAME" : "MOVIE");

            Dictionary<string, object> outMeta = new Dictionary<string, object>();
            outMeta["title"] = CleanOmdbStr(res, "Title");
            outMeta["mediaType"] = mappedOmdbType;
            outMeta["posterUrl"] = poster;
            outMeta["backdropUrl"] = "";
            outMeta["overview"] = CleanOmdbStr(res, "Plot");
            outMeta["releaseYear"] = yr;
            outMeta["communityRating"] = rating;
            outMeta["contentRating"] = NormalizeContentRating(CleanOmdbStr(res, "Rated"));
            outMeta["genres"] = genres;
            outMeta["cast"] = cast;
            outMeta["director"] = CleanOmdbStr(res, "Director");
            outMeta["imdbId"] = CleanOmdbStr(res, "imdbID");
            outMeta["tmdbId"] = "";
            outMeta["providerName"] = "OMDb";
            return outMeta;
        }

        private Dictionary<string, object> LookupOmdbById(string apiKey, string imdbId)
        {
            Dictionary<string, object> res = HttpGetJsonSafe(
                "https://www.omdbapi.com/?apikey=" + Uri.EscapeDataString(apiKey) + "&i=" + Uri.EscapeDataString(imdbId) + "&plot=full"
            );
            return BuildOmdbMeta(res);
        }

        private Dictionary<string, object> LookupOmdbMetadata(string apiKey, string title, int? year, string mediaKind)
        {
            string mlower = (mediaKind ?? "movie").ToLowerInvariant();
            string otype = (mlower == "game" || mlower == "videogame") ? "game" : ((mlower == "series" || mlower == "tv" || mlower == "episode") ? "series" : "movie");
            string yq = year.HasValue ? "&y=" + year.Value : "";
            Dictionary<string, object> res = HttpGetJsonSafe(
                "https://www.omdbapi.com/?apikey=" + Uri.EscapeDataString(apiKey) + "&t=" + Uri.EscapeDataString(title) + "&type=" + otype + yq + "&plot=full"
            );
            string okFlag = res != null && res.ContainsKey("Response") && res["Response"] != null ? res["Response"].ToString() : "";
            if (!string.Equals(okFlag, "True", StringComparison.OrdinalIgnoreCase) && year.HasValue)
            {
                res = HttpGetJsonSafe(
                    "https://www.omdbapi.com/?apikey=" + Uri.EscapeDataString(apiKey) + "&t=" + Uri.EscapeDataString(title) + "&plot=full"
                );
                okFlag = res != null && res.ContainsKey("Response") && res["Response"] != null ? res["Response"].ToString() : "";
            }
            if (!string.Equals(okFlag, "True", StringComparison.OrdinalIgnoreCase))
            {
                Dictionary<string, object> searchRes = HttpGetJsonSafe(
                    "https://www.omdbapi.com/?apikey=" + Uri.EscapeDataString(apiKey) + "&s=" + Uri.EscapeDataString(title) + yq
                );
                System.Collections.ArrayList hits = searchRes != null && searchRes.ContainsKey("Search") ? searchRes["Search"] as System.Collections.ArrayList : null;
                if (hits != null && hits.Count > 0)
                {
                    Dictionary<string, object> h0 = hits[0] as Dictionary<string, object>;
                    if (h0 != null && h0.ContainsKey("imdbID") && h0["imdbID"] != null)
                    {
                        return LookupOmdbById(apiKey, h0["imdbID"].ToString());
                    }
                }
            }
            return BuildOmdbMeta(res);
        }

        private List<Dictionary<string, object>> SearchPrivateMetadataCandidates(
            string title,
            int? year,
            string mediaType,
            string imdbId,
            string tmdbId,
            out bool providerConfigured)
        {
            string tmdbKey;
            string omdbKey;
            LoadPrivateMetadataKeys(out tmdbKey, out omdbKey);
            providerConfigured = true;
            List<Dictionary<string, object>> results = new List<Dictionary<string, object>>();

            string cleanTitle = (title ?? "").Trim();
            string cleanImdb = (imdbId ?? "").Trim();
            string cleanTmdb = (tmdbId ?? "").Trim();
            string mtUpper = (mediaType ?? "MOVIE").ToUpperInvariant();
            bool isGame = (mtUpper == "GAME" || mtUpper == "VIDEOGAME");
            bool isSeries = (!isGame) && (mtUpper == "TV" || mtUpper == "SERIES" || mtUpper == "EPISODE");
            string kindArg = isGame ? "game" : (isSeries ? "tv" : "movie");
            HashSet<string> seen = new HashSet<string>();

            if (!string.IsNullOrEmpty(cleanTmdb) && !string.IsNullOrEmpty(tmdbKey))
            {
                bool dummy;
                Dictionary<string, object> exact = LookupPrivateMetadata(cleanTitle, year, kindArg, false, out dummy, cleanTmdb, "", null, null);
                if (exact != null) { results.Add(exact); return results; }
            }
            if (!string.IsNullOrEmpty(cleanImdb))
            {
                bool dummy2;
                Dictionary<string, object> exactImdb = LookupPrivateMetadata(cleanTitle, year, kindArg, false, out dummy2, "", cleanImdb, null, null);
                if (exactImdb != null) { results.Add(exactImdb); return results; }
            }
            if (string.IsNullOrEmpty(cleanTitle)) return results;

            List<Dictionary<string, object>> imdbCands = SearchImdbSuggestions(cleanTitle, kindArg, year, false);
            foreach (Dictionary<string, object> ic in imdbCands)
            {
                string iid = ic.ContainsKey("imdbId") ? Convert.ToString(ic["imdbId"] ?? "") : "";
                if (!string.IsNullOrEmpty(iid) && !seen.Contains("imdb:" + iid))
                {
                    seen.Add("imdb:" + iid);
                    results.Add(ic);
                }
            }

            if (!string.IsNullOrEmpty(tmdbKey) && !isGame)
            {
                string ep = isSeries ? "search/tv" : "search/movie";
                string yq = year.HasValue ? (isSeries ? "&first_air_date_year=" : "&year=") + year.Value : "";
                Dictionary<string, object> res = HttpGetJsonSafe(
                    "https://api.themoviedb.org/3/" + ep + "?api_key=" + Uri.EscapeDataString(tmdbKey) + "&query=" + Uri.EscapeDataString(cleanTitle) + yq + "&include_adult=false"
                );
                System.Collections.ArrayList hits = res != null && res.ContainsKey("results") ? res["results"] as System.Collections.ArrayList : null;
                if ((hits == null || hits.Count == 0) && year.HasValue)
                {
                    res = HttpGetJsonSafe(
                        "https://api.themoviedb.org/3/" + ep + "?api_key=" + Uri.EscapeDataString(tmdbKey) + "&query=" + Uri.EscapeDataString(cleanTitle) + "&include_adult=false"
                    );
                    hits = res != null && res.ContainsKey("results") ? res["results"] as System.Collections.ArrayList : null;
                }
                if (hits == null || hits.Count == 0)
                {
                    res = HttpGetJsonSafe(
                        "https://api.themoviedb.org/3/search/multi?api_key=" + Uri.EscapeDataString(tmdbKey) + "&query=" + Uri.EscapeDataString(cleanTitle) + "&include_adult=false"
                    );
                    hits = res != null && res.ContainsKey("results") ? res["results"] as System.Collections.ArrayList : null;
                }
                if (hits != null)
                {
                    int taken = 0;
                    foreach (object cObj in hits)
                    {
                        Dictionary<string, object> cand = cObj as Dictionary<string, object>;
                        if (cand == null || !cand.ContainsKey("id")) continue;
                        string cid = Convert.ToString(cand["id"]);
                        string kind = cand.ContainsKey("media_type") && cand["media_type"] != null ? cand["media_type"].ToString() : (isSeries ? "tv" : "movie");
                        if (kind != "movie" && kind != "tv") continue;
                        string dedupe = "tmdb:" + kind + ":" + cid;
                        if (string.IsNullOrEmpty(cid) || seen.Contains(dedupe)) continue;
                        seen.Add(dedupe);

                        string ds = cand.ContainsKey("release_date") && cand["release_date"] != null ? cand["release_date"].ToString() : "";
                        if (string.IsNullOrEmpty(ds) && cand.ContainsKey("first_air_date") && cand["first_air_date"] != null) ds = cand["first_air_date"].ToString();
                        int? yrVal = null;
                        int yrNum;
                        if (ds.Length >= 4 && int.TryParse(ds.Substring(0, 4), out yrNum)) yrVal = yrNum;

                        double? rate = null;
                        if (cand.ContainsKey("vote_average") && cand["vote_average"] != null)
                        {
                            double rv = Convert.ToDouble(cand["vote_average"]);
                            if (rv > 0) rate = Math.Round(rv, 1);
                        }

                        string cTitle = cand.ContainsKey("title") && cand["title"] != null ? cand["title"].ToString().Trim() : "";
                        if (string.IsNullOrEmpty(cTitle) && cand.ContainsKey("name") && cand["name"] != null) cTitle = cand["name"].ToString().Trim();
                        string pPath = cand.ContainsKey("poster_path") && cand["poster_path"] != null ? cand["poster_path"].ToString() : "";
                        string bPath = cand.ContainsKey("backdrop_path") && cand["backdrop_path"] != null ? cand["backdrop_path"].ToString() : "";

                        Dictionary<string, object> cOut = new Dictionary<string, object>();
                        cOut["tmdbId"] = cid;
                        cOut["imdbId"] = "";
                        cOut["title"] = cTitle;
                        cOut["releaseYear"] = yrVal;
                        cOut["mediaType"] = kind == "tv" ? "SERIES" : "MOVIE";
                        cOut["overview"] = cand.ContainsKey("overview") && cand["overview"] != null ? cand["overview"].ToString().Trim() : "";
                        cOut["posterUrl"] = !string.IsNullOrEmpty(pPath) ? "https://image.tmdb.org/t/p/w342" + pPath : "";
                        cOut["backdropUrl"] = !string.IsNullOrEmpty(bPath) ? "https://image.tmdb.org/t/p/w780" + bPath : "";
                        cOut["communityRating"] = rate;
                        cOut["providerName"] = "TMDb";
                        results.Add(cOut);
                        taken++;
                        if (taken >= 8) break;
                    }
                }
            }

            if (!string.IsNullOrEmpty(omdbKey))
            {
                string otype = isGame ? "game" : (isSeries ? "series" : "movie");
                string yq = year.HasValue ? "&y=" + year.Value : "";
                Dictionary<string, object> searchRes = HttpGetJsonSafe(
                    "https://www.omdbapi.com/?apikey=" + Uri.EscapeDataString(omdbKey) + "&s=" + Uri.EscapeDataString(cleanTitle) + "&type=" + otype + yq
                );
                System.Collections.ArrayList hits = searchRes != null && searchRes.ContainsKey("Search") ? searchRes["Search"] as System.Collections.ArrayList : null;
                if ((hits == null || hits.Count == 0) && year.HasValue)
                {
                    searchRes = HttpGetJsonSafe(
                        "https://www.omdbapi.com/?apikey=" + Uri.EscapeDataString(omdbKey) + "&s=" + Uri.EscapeDataString(cleanTitle)
                    );
                    hits = searchRes != null && searchRes.ContainsKey("Search") ? searchRes["Search"] as System.Collections.ArrayList : null;
                }
                if (hits != null)
                {
                    int taken = 0;
                    foreach (object cObj in hits)
                    {
                        Dictionary<string, object> cand = cObj as Dictionary<string, object>;
                        if (cand == null) continue;
                        string iid = CleanOmdbStr(cand, "imdbID");
                        if (string.IsNullOrEmpty(iid) || seen.Contains("imdb:" + iid)) continue;
                        seen.Add("imdb:" + iid);

                        string poster = CleanOmdbStr(cand, "Poster");
                        if (poster.StartsWith("http://", StringComparison.OrdinalIgnoreCase)) poster = "https://" + poster.Substring(7);
                        string yrRaw = CleanOmdbStr(cand, "Year");
                        int? yrVal = null;
                        int yNum;
                        if (yrRaw.Length >= 4 && int.TryParse(yrRaw.Substring(0, 4), out yNum)) yrVal = yNum;

                        string rawOT = CleanOmdbStr(cand, "Type").ToLowerInvariant();
                        string mappedOT = rawOT == "game" ? "GAME" : (rawOT == "series" ? "SERIES" : "MOVIE");

                        Dictionary<string, object> cOut = new Dictionary<string, object>();
                        cOut["tmdbId"] = "";
                        cOut["imdbId"] = iid;
                        cOut["title"] = CleanOmdbStr(cand, "Title");
                        cOut["releaseYear"] = yrVal;
                        cOut["mediaType"] = mappedOT;
                        cOut["overview"] = "";
                        cOut["posterUrl"] = poster;
                        cOut["backdropUrl"] = "";
                        cOut["communityRating"] = null;
                        cOut["providerName"] = "OMDb";
                        results.Add(cOut);
                        taken++;
                        if (taken >= 6) break;
                    }
                }
            }
            return results;
        }

        private Dictionary<string, object> EnrichItemMetadata(string itemId, bool force, out bool providerConfigured)
        {
            providerConfigured = true;
            MediaEntry entry;
            MediaMetadataInfo existing;
            lock (_syncLock)
            {
                entry = _catalogById.ContainsKey(itemId) ? _catalogById[itemId] : null;
                existing = (_state.MetadataById != null && _state.MetadataById.ContainsKey(itemId)) ? _state.MetadataById[itemId] : null;
            }
            if (entry == null || entry.MediaType == "AUDIO") return null;
            if (!force && existing != null && existing.IsManualOverride)
            {
                return MetadataInfoToDict(existing);
            }

            string qTitle;
            int? qYear;
            string qKind;
            ParseMediaQueryForEntry(entry, out qTitle, out qYear, out qKind);
            Dictionary<string, object> matched = LookupPrivateMetadata(
                qTitle, qYear, qKind, false, out providerConfigured, "", "", entry.SeasonNumber, entry.EpisodeNumber
            );
            if (matched == null) return null;

            Dictionary<string, object> payload = new Dictionary<string, object>(matched);
            if (entry.MediaType == "EPISODE")
            {
                string fetchedTitle = payload.ContainsKey("title") ? Convert.ToString(payload["title"] ?? "").Trim() : "";
                if (string.IsNullOrEmpty(fetchedTitle))
                {
                    payload["title"] = entry.Title;
                }
                payload["mediaType"] = "EPISODE";
            }
            else if (entry.MediaType == "GAME")
            {
                payload["mediaType"] = "GAME";
            }
            return ApplyItemMetadata(itemId, payload, false);
        }

        private void TriggerBackgroundEnrichment(bool force)
        {
            lock (_syncLock)
            {
                if (_isEnrichingAll) return;
                _isEnrichingAll = true;
            }

            Thread t = new Thread((ThreadStart)delegate
            {
                int matchedCount = 0;
                try
                {
                    List<MediaEntry> snapshot;
                    Dictionary<string, MediaMetadataInfo> metaSnap;
                    lock (_syncLock)
                    {
                        snapshot = new List<MediaEntry>(_catalog);
                        metaSnap = new Dictionary<string, MediaMetadataInfo>(_state.MetadataById);
                    }
                    foreach (MediaEntry entry in snapshot)
                    {
                        if (entry.MediaType == "AUDIO") continue;
                        MediaMetadataInfo ex = metaSnap.ContainsKey(entry.Id) ? metaSnap[entry.Id] : null;
                        if (ex != null && ex.IsManualOverride) continue;
                        bool needsEpisodeImg = (entry.MediaType == "EPISODE") &&
                            (ex == null || string.IsNullOrEmpty(ex.BackdropUrl) ||
                             (!string.IsNullOrEmpty(ex.SeriesPosterUrl) && string.Equals(ex.BackdropUrl, ex.SeriesPosterUrl, StringComparison.OrdinalIgnoreCase)));
                        if (!force && !needsEpisodeImg && ex != null && (!string.IsNullOrEmpty(ex.PosterUrl) || !string.IsNullOrEmpty(ex.SeriesPosterUrl) || !string.IsNullOrEmpty(ex.Overview))) continue;

                        bool provOk;
                        Dictionary<string, object> matched = EnrichItemMetadata(entry.Id, force, out provOk);
                        if (!provOk) break;
                        if (matched != null) matchedCount++;
                        Thread.Sleep(220);
                    }
                }
                finally
                {
                    lock (_syncLock) { _isEnrichingAll = false; }
                    if (matchedCount > 0)
                    {
                        AppendLog("Auto-matched IMDb/TMDb/OMDb metadata for " + matchedCount + " titles.");
                    }
                    RunOnUi(delegate
                    {
                        UpdateMetaKeyStatusLabel();
                        if (_libraryPage != null && _libraryPage.Visible) RenderActiveTab();
                    });
                }
            });
            t.IsBackground = true;
            t.Start();
        }

        private static List<string> ExtractStringList(Dictionary<string, object> payload, string key)
        {
            List<string> list = new List<string>();
            if (payload == null || !payload.ContainsKey(key) || payload[key] == null) return list;
            System.Collections.IEnumerable seq = payload[key] as System.Collections.IEnumerable;
            if (seq != null && !(payload[key] is string))
            {
                foreach (object o in seq)
                {
                    string s = o != null ? o.ToString().Trim() : "";
                    if (!string.IsNullOrEmpty(s)) list.Add(s);
                }
            }
            else
            {
                foreach (string part in payload[key].ToString().Split(','))
                {
                    string s = part.Trim();
                    if (!string.IsNullOrEmpty(s)) list.Add(s);
                }
            }
            return list;
        }

        private static Dictionary<string, object> MetadataInfoToDict(MediaMetadataInfo m)
        {
            if (m == null) return null;
            return new Dictionary<string, object>
            {
                { "title", m.Title ?? "" },
                { "mediaType", m.MediaType ?? "" },
                { "posterUrl", m.PosterUrl ?? "" },
                { "seriesPosterUrl", m.SeriesPosterUrl ?? "" },
                { "seriesOverview", m.SeriesOverview ?? "" },
                { "backdropUrl", m.BackdropUrl ?? "" },
                { "overview", m.Overview ?? "" },
                { "releaseYear", m.ReleaseYear },
                { "communityRating", m.CommunityRating },
                { "contentRating", m.ContentRating ?? "" },
                { "genres", m.Genres ?? new List<string>() },
                { "cast", m.Cast ?? new List<string>() },
                { "director", m.Director ?? "" },
                { "imdbId", m.ImdbId ?? "" },
                { "tmdbId", m.TmdbId ?? "" },
                { "providerName", m.ProviderName ?? "" },
                { "isManualOverride", m.IsManualOverride },
                { "updatedAt", m.UpdatedAt }
            };
        }

        private Dictionary<string, object> ApplyItemMetadata(string itemId, Dictionary<string, object> payload, bool manual)
        {
            MediaEntry entry;
            MediaMetadataInfo existing;
            lock (_syncLock)
            {
                entry = _catalogById.ContainsKey(itemId) ? _catalogById[itemId] : null;
                if (entry == null) return null;
                existing = (_state.MetadataById != null && _state.MetadataById.ContainsKey(itemId)) ? _state.MetadataById[itemId] : null;
            }

            bool fetchFull = payload.ContainsKey("fetchFullDetails") && payload["fetchFullDetails"] != null && Convert.ToBoolean(payload["fetchFullDetails"]);
            string pTmdb = payload.ContainsKey("tmdbId") && payload["tmdbId"] != null ? payload["tmdbId"].ToString().Trim() : "";
            string pImdb = payload.ContainsKey("imdbId") && payload["imdbId"] != null ? payload["imdbId"].ToString().Trim() : "";
            if (fetchFull && (!string.IsNullOrEmpty(pTmdb) || !string.IsNullOrEmpty(pImdb)))
            {
                string mt = payload.ContainsKey("mediaType") && payload["mediaType"] != null ? payload["mediaType"].ToString() : entry.MediaType;
                string kindStr = string.Equals(mt, "GAME", StringComparison.OrdinalIgnoreCase)
                    ? "game"
                    : ((string.Equals(mt, "SERIES", StringComparison.OrdinalIgnoreCase) || string.Equals(mt, "EPISODE", StringComparison.OrdinalIgnoreCase) || string.Equals(mt, "TV", StringComparison.OrdinalIgnoreCase)) ? "tv" : "movie");
                bool dummyProv;
                Dictionary<string, object> full = LookupPrivateMetadata(
                    payload.ContainsKey("title") && payload["title"] != null ? payload["title"].ToString() : entry.Title,
                    null,
                    kindStr,
                    false,
                    out dummyProv,
                    pTmdb,
                    pImdb,
                    entry.SeasonNumber,
                    entry.EpisodeNumber
                );
                if (full != null)
                {
                    payload = new Dictionary<string, object>(full);
                    if (entry.MediaType == "EPISODE")
                    {
                        string ft = payload.ContainsKey("title") ? Convert.ToString(payload["title"] ?? "").Trim() : "";
                        if (string.IsNullOrEmpty(ft)) payload["title"] = entry.Title;
                        payload["mediaType"] = "EPISODE";
                    }
                    else if (entry.MediaType == "GAME")
                    {
                        payload["mediaType"] = "GAME";
                    }
                }
            }

            MediaMetadataInfo next = new MediaMetadataInfo();
            next.Title = payload.ContainsKey("title")
                ? Convert.ToString(payload["title"] ?? "").Trim()
                : (existing != null ? existing.Title ?? "" : "");
            next.MediaType = payload.ContainsKey("mediaType") && payload["mediaType"] != null && !string.IsNullOrEmpty(payload["mediaType"].ToString().Trim())
                ? payload["mediaType"].ToString().Trim().ToUpperInvariant()
                : ((existing != null && !string.IsNullOrEmpty(existing.MediaType)) ? existing.MediaType : entry.MediaType);
            next.PosterUrl = payload.ContainsKey("posterUrl")
                ? Convert.ToString(payload["posterUrl"] ?? "").Trim()
                : (existing != null ? existing.PosterUrl ?? "" : "");
            next.SeriesPosterUrl = payload.ContainsKey("seriesPosterUrl")
                ? Convert.ToString(payload["seriesPosterUrl"] ?? "").Trim()
                : (existing != null ? existing.SeriesPosterUrl ?? "" : "");
            next.SeriesOverview = payload.ContainsKey("seriesOverview")
                ? Convert.ToString(payload["seriesOverview"] ?? "").Trim()
                : (existing != null ? existing.SeriesOverview ?? "" : "");
            next.BackdropUrl = payload.ContainsKey("backdropUrl")
                ? Convert.ToString(payload["backdropUrl"] ?? "").Trim()
                : (existing != null ? existing.BackdropUrl ?? "" : "");
            next.Overview = payload.ContainsKey("overview")
                ? Convert.ToString(payload["overview"] ?? "").Trim()
                : (existing != null ? existing.Overview ?? "" : "");

            int? yrVal = null;
            int yOut;
            if (payload.ContainsKey("releaseYear") && payload["releaseYear"] != null && int.TryParse(payload["releaseYear"].ToString().Trim(), out yOut))
            {
                yrVal = yOut;
            }
            next.ReleaseYear = yrVal.HasValue ? yrVal : (payload.ContainsKey("releaseYear") ? (int?)null : (existing != null ? existing.ReleaseYear : null));

            double? rtVal = null;
            double rOut;
            if (payload.ContainsKey("communityRating") && payload["communityRating"] != null &&
                double.TryParse(payload["communityRating"].ToString().Trim(), System.Globalization.NumberStyles.Any, System.Globalization.CultureInfo.InvariantCulture, out rOut))
            {
                rtVal = Math.Round(rOut, 1);
            }
            next.CommunityRating = rtVal.HasValue ? rtVal : (payload.ContainsKey("communityRating") ? (double?)null : (existing != null ? existing.CommunityRating : null));
            next.ContentRating = payload.ContainsKey("contentRating")
                ? NormalizeContentRating(Convert.ToString(payload["contentRating"] ?? ""))
                : (existing != null ? NormalizeContentRating(existing.ContentRating) : "");

            next.Genres = payload.ContainsKey("genres")
                ? ExtractStringList(payload, "genres")
                : (existing != null && existing.Genres != null ? new List<string>(existing.Genres) : new List<string>());
            List<string> parsedCast = payload.ContainsKey("cast")
                ? ExtractStringList(payload, "cast")
                : (existing != null && existing.Cast != null ? new List<string>(existing.Cast) : new List<string>());
            if (parsedCast.Count > 12) parsedCast = parsedCast.GetRange(0, 12);
            next.Cast = parsedCast;

            next.Director = payload.ContainsKey("director")
                ? Convert.ToString(payload["director"] ?? "").Trim()
                : (existing != null ? existing.Director ?? "" : "");
            next.ImdbId = payload.ContainsKey("imdbId")
                ? Convert.ToString(payload["imdbId"] ?? "").Trim()
                : (existing != null ? existing.ImdbId ?? "" : "");
            next.TmdbId = payload.ContainsKey("tmdbId")
                ? Convert.ToString(payload["tmdbId"] ?? "").Trim()
                : (existing != null ? existing.TmdbId ?? "" : "");
            next.ProviderName = payload.ContainsKey("providerName") && payload["providerName"] != null && !string.IsNullOrEmpty(payload["providerName"].ToString().Trim())
                ? payload["providerName"].ToString().Trim()
                : (manual ? "Manual Edit" : "Auto");
            next.IsManualOverride = manual;
            next.UpdatedAt = ToUnixMs(DateTime.UtcNow);

            lock (_syncLock)
            {
                if (_state.MetadataById == null) _state.MetadataById = new Dictionary<string, MediaMetadataInfo>();
                _state.MetadataById[itemId] = next;
                SaveState();
            }
            AppendLog("Updated metadata for '" + entry.Title + "' (" + next.ProviderName + ").");
            return MetadataInfoToDict(next);
        }

        private Dictionary<string, object> ResetItemMetadata(string itemId)
        {
            MediaEntry entry;
            lock (_syncLock)
            {
                entry = _catalogById.ContainsKey(itemId) ? _catalogById[itemId] : null;
                if (entry == null) return null;
                if (_state.MetadataById != null) _state.MetadataById.Remove(itemId);
                SaveState();
            }
            if (entry.MediaType != "AUDIO")
            {
                bool provOk;
                return EnrichItemMetadata(itemId, true, out provOk);
            }
            return null;
        }

        private void ShowMediaDetailsDialog(MediaEntry item)
        {
            if (item == null) return;
            MediaMetadataInfo meta = null;
            lock (_syncLock)
            {
                if (_state.MetadataById != null && _state.MetadataById.ContainsKey(item.Id))
                {
                    meta = _state.MetadataById[item.Id];
                }
            }

            string effTitle = (meta != null && !string.IsNullOrEmpty(meta.Title)) ? meta.Title : item.Title;
            string effType = (meta != null && !string.IsNullOrEmpty(meta.MediaType)) ? meta.MediaType : item.MediaType;
            int? effYear = (meta != null && meta.ReleaseYear.HasValue) ? meta.ReleaseYear : item.ReleaseYear;
            double? effRating = meta != null ? meta.CommunityRating : null;
            string effOverview = (meta != null && !string.IsNullOrEmpty(meta.Overview))
                ? meta.Overview
                : ((meta != null && !string.IsNullOrEmpty(meta.SeriesOverview))
                    ? meta.SeriesOverview
                    : "No overview fetched yet. Use Fix Match to search IMDb / TMDb / OMDb or edit details manually.");
            string effPoster = "";
            if (effType == "EPISODE")
            {
                string sRefDlg = meta != null ? (meta.SeriesPosterUrl ?? "") : "";
                if (meta != null && !string.IsNullOrEmpty(meta.BackdropUrl) &&
                    !string.Equals(meta.BackdropUrl, sRefDlg, StringComparison.OrdinalIgnoreCase))
                {
                    effPoster = meta.BackdropUrl;
                }
                else if (meta != null && !string.IsNullOrEmpty(meta.PosterUrl) &&
                    !string.Equals(meta.PosterUrl, sRefDlg, StringComparison.OrdinalIgnoreCase))
                {
                    effPoster = meta.PosterUrl;
                }
            }
            else
            {
                effPoster = (meta != null && !string.IsNullOrEmpty(meta.PosterUrl))
                    ? meta.PosterUrl
                    : ((meta != null && !string.IsNullOrEmpty(meta.SeriesPosterUrl)) ? meta.SeriesPosterUrl : "");
            }
            string effDirector = (meta != null && !string.IsNullOrEmpty(meta.Director)) ? meta.Director : "";
            string effProvider = (meta != null && !string.IsNullOrEmpty(meta.ProviderName)) ? meta.ProviderName : "Local Scan";
            string effGenres = (meta != null && meta.Genres != null && meta.Genres.Count > 0) ? string.Join(", ", meta.Genres.ToArray()) : (item.Subtitle ?? "");
            string effCast = (meta != null && meta.Cast != null && meta.Cast.Count > 0) ? string.Join(", ", meta.Cast.ToArray()) : "";

            Form dlg = new Form();
            dlg.Text = effTitle + " - Details";
            dlg.Size = new Size(760, 520);
            dlg.FormBorderStyle = FormBorderStyle.FixedDialog;
            dlg.MaximizeBox = false;
            dlg.MinimizeBox = false;
            dlg.StartPosition = FormStartPosition.CenterParent;
            dlg.BackColor = _bg;
            dlg.ForeColor = _textPrimary;
            if (_appIcon != null) try { dlg.Icon = _appIcon; } catch { }

            CinemaPosterCanvas posterCanvas = new CinemaPosterCanvas();
            posterCanvas.Location = new Point(22, 20);
            posterCanvas.Size = new Size(210, 315);
            posterCanvas.AccentColor = effType == "GAME" ? _gold : ((effType == "EPISODE" || effType == "SERIES") ? _purple : (effType == "AUDIO" ? _green : _cyan));
            posterCanvas.CategoryKind = effType == "GAME" ? "game" : ((effType == "EPISODE" || effType == "SERIES") ? "tv" : (effType == "AUDIO" ? "music" : "movie"));
            posterCanvas.FallbackSubLabel = effType;
            if (effRating.HasValue && effRating.Value > 0)
            {
                posterCanvas.BadgeTopLeft = string.Format("{0:0.0}", effRating.Value);
            }

            if (effType == "EPISODE")
            {
                string epLocalDlg = GetEpisodeSpecificLocalArtworkPath(item);
                if (!string.IsNullOrEmpty(effPoster) && effPoster.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                {
                    Image cached = TryGetOrFetchRemotePosterForCanvas(effPoster, posterCanvas);
                    if (cached != null) posterCanvas.SetSourceImage(cached);
                }
                else if (!string.IsNullOrEmpty(epLocalDlg))
                {
                    Image localImg = CyberUiAssets.LoadImageUnlocked(epLocalDlg);
                    if (localImg != null)
                    {
                        posterCanvas.SetSourceImage(localImg);
                        localImg.Dispose();
                    }
                }
            }
            else
            {
                Image localImg = CyberUiAssets.LoadImageUnlocked(item.PosterPath);
                if (localImg != null)
                {
                    posterCanvas.SetSourceImage(localImg);
                    localImg.Dispose();
                }
                else if (!string.IsNullOrEmpty(effPoster) && effPoster.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                {
                    Image cached = TryGetOrFetchRemotePosterForCanvas(effPoster, posterCanvas);
                    if (cached != null) posterCanvas.SetSourceImage(cached);
                }
            }

            Label lblTitle = new Label();
            lblTitle.Text = effTitle;
            lblTitle.Font = new Font("Segoe UI", 17f, FontStyle.Bold);
            lblTitle.ForeColor = _textPrimary;
            lblTitle.Location = new Point(250, 20);
            lblTitle.Size = new Size(476, 46);

            List<string> chips = new List<string>();
            if (effYear.HasValue) chips.Add(effYear.Value.ToString());
            chips.Add(effType);
            if (meta != null && !string.IsNullOrEmpty(meta.ContentRating)) chips.Add(meta.ContentRating);
            chips.Add(item.CodecBadge);
            if (effRating.HasValue) chips.Add("IMDb " + string.Format("{0:0.0}", effRating.Value));
            chips.Add(effProvider + (meta != null && meta.IsManualOverride ? " (Manual)" : ""));

            Label lblMeta = new Label();
            lblMeta.Text = string.Join("  |  ", chips.ToArray());
            lblMeta.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            lblMeta.ForeColor = _cyan;
            lblMeta.Location = new Point(250, 70);
            lblMeta.Size = new Size(476, 22);

            Label lblGenreRow = new Label();
            lblGenreRow.Text = "Genres: " + effGenres + (string.IsNullOrEmpty(effDirector) ? "" : "   |   Director: " + effDirector);
            lblGenreRow.Font = new Font("Segoe UI", 9f);
            lblGenreRow.ForeColor = _textSecondary;
            lblGenreRow.Location = new Point(250, 96);
            lblGenreRow.Size = new Size(476, 22);

            TextBox txtPlot = new TextBox();
            txtPlot.Location = new Point(250, 126);
            txtPlot.Size = new Size(476, 152);
            txtPlot.Multiline = true;
            txtPlot.ReadOnly = true;
            txtPlot.ScrollBars = ScrollBars.Vertical;
            txtPlot.BackColor = _surface;
            txtPlot.ForeColor = _textPrimary;
            txtPlot.BorderStyle = BorderStyle.FixedSingle;
            txtPlot.Font = new Font("Segoe UI", 9.5f);
            txtPlot.Text = effOverview;

            Label lblCast = new Label();
            lblCast.Text = string.IsNullOrEmpty(effCast) ? ("File: " + Path.GetFileName(item.FilePath)) : ("Cast: " + effCast);
            lblCast.Font = new Font("Segoe UI", 9f);
            lblCast.ForeColor = _textSecondary;
            lblCast.Location = new Point(250, 288);
            lblCast.Size = new Size(476, 46);

            Label lblOrig = new Label();
            lblOrig.Text = "File: " + item.Title + " (" + FormatBytes(item.FileSizeBytes) + ")";
            lblOrig.Font = new Font("Segoe UI", 8.5f);
            lblOrig.ForeColor = _textSecondary;
            lblOrig.Location = new Point(22, 352);
            lblOrig.Size = new Size(704, 24);

            CyberPillButton btnWatch = CreatePillButton(item.MediaType == "AUDIO" ? "Listen Now" : "Watch Now", _green, _bg, 146, 38, 19, _cyan);
            btnWatch.LeftGlyph = "play";
            btnWatch.GradientStartColor = _green;
            btnWatch.GradientEndColor = _cyan;
            btnWatch.Location = new Point(22, 412);
            btnWatch.Click += delegate
            {
                dlg.Close();
                PlayMediaItem(item, _catalog);
            };

            CyberPillButton btnWeb = CreatePillButton("Website Player", _surfaceAlt, _sky, 142, 38, 19, _border);
            btnWeb.LeftGlyph = "theater";
            btnWeb.Location = new Point(178, 412);
            btnWeb.Click += delegate
            {
                dlg.Close();
                OpenItemInWebTheater(item);
            };

            CyberPillButton btnFix = CreatePillButton("Fix Match / Edit", _surfaceAlt, _cyan, 136, 38, 19, _border);
            btnFix.Location = new Point(330, 412);
            btnFix.Click += delegate
            {
                dlg.Close();
                ShowFixMetadataDialog(item);
            };

            string dummySubP;
            string dummySubL;
            bool hasItemSubs = FindSubtitleForItem(item.Id, item.FilePath, out dummySubP, out dummySubL);
            CyberPillButton btnSub = null;
            if (effType == "MOVIE" || effType == "EPISODE" || effType == "VIDEO")
            {
                btnSub = CreatePillButton(hasItemSubs ? "Subtitles" : "Create Subtitles", _surfaceAlt, hasItemSubs ? _green : _purple, 136, 38, 19, hasItemSubs ? _green : _purple);
                btnSub.Location = new Point(474, 412);
                btnSub.Click += delegate
                {
                    dlg.Close();
                    ShowSubtitleCreatorDialog(item);
                };
            }

            CyberPillButton btnClose = CreatePillButton("Close", _surfaceAlt, _textPrimary, 108, 38, 19, _border);
            btnClose.Location = new Point(618, 412);
            btnClose.Click += delegate { dlg.Close(); };

            dlg.Controls.Add(posterCanvas);
            dlg.Controls.Add(lblTitle);
            dlg.Controls.Add(lblMeta);
            dlg.Controls.Add(lblGenreRow);
            dlg.Controls.Add(txtPlot);
            dlg.Controls.Add(lblCast);
            dlg.Controls.Add(lblOrig);
            dlg.Controls.Add(btnWatch);
            dlg.Controls.Add(btnWeb);
            dlg.Controls.Add(btnFix);
            if (btnSub != null) dlg.Controls.Add(btnSub);
            dlg.Controls.Add(btnClose);
            dlg.ShowDialog(this);
        }

        private void ShowSubtitleCreatorDialog(MediaEntry item)
        {
            if (item == null) return;
            Form dlg = new Form();
            dlg.Text = "Create & Manage Subtitles - " + item.Title;
            dlg.Size = new Size(780, 610);
            dlg.FormBorderStyle = FormBorderStyle.FixedDialog;
            dlg.MaximizeBox = false;
            dlg.MinimizeBox = false;
            dlg.StartPosition = FormStartPosition.CenterParent;
            dlg.BackColor = _bg;
            dlg.ForeColor = _textPrimary;
            if (_appIcon != null) try { dlg.Icon = _appIcon; } catch { }

            string existContent;
            string existMime;
            string existLabel;
            bool hasExisting = GetItemSubtitles(item.Id, "vtt", out existContent, out existMime, out existLabel);

            Label lblHeader = new Label();
            lblHeader.Text = hasExisting ? ("Active Subtitles: " + existLabel) : "No Subtitles Found - Create, Auto-Generate, or Import (.SRT / .VTT)";
            lblHeader.Font = new Font("Segoe UI", 10.5f, FontStyle.Bold);
            lblHeader.ForeColor = hasExisting ? _green : _purple;
            lblHeader.Location = new Point(20, 14);
            lblHeader.Size = new Size(730, 24);

            Label lblCueHint = MakeLabel("Add Quick Timestamped Cue (HH:MM:SS or MM:SS):", 20, 46, _textSecondary);
            TextBox txtStart = MakeTextBox("00:00:00", 20, 68, 92, _surfaceAlt, _textPrimary);
            TextBox txtEnd = MakeTextBox("00:00:04", 118, 68, 92, _surfaceAlt, _textPrimary);
            TextBox txtLine = MakeTextBox("", 216, 68, 412, _surfaceAlt, _textPrimary);
            CyberPillButton btnAddCue = CreatePillButton("+ Add Cue", _cyan, _bg, 114, 28, 14, _cyan);
            btnAddCue.Location = new Point(636, 65);

            TextBox txtEditor = new TextBox();
            txtEditor.Location = new Point(20, 108);
            txtEditor.Size = new Size(730, 378);
            txtEditor.Multiline = true;
            txtEditor.ScrollBars = ScrollBars.Both;
            txtEditor.WordWrap = false;
            txtEditor.Font = new Font("Consolas", 9.5f);
            txtEditor.BackColor = _surface;
            txtEditor.ForeColor = _textPrimary;
            txtEditor.BorderStyle = BorderStyle.FixedSingle;
            txtEditor.Text = hasExisting ? existContent.Replace("\n", Environment.NewLine) : ("WEBVTT" + Environment.NewLine + Environment.NewLine);

            Label lblStatus = new Label();
            lblStatus.Text = "Edit WebVTT/SRT directly, click Auto-Generate, or import an .SRT / .VTT file.";
            lblStatus.Font = new Font("Segoe UI", 8.5f);
            lblStatus.ForeColor = _textSecondary;
            lblStatus.Location = new Point(20, 492);
            lblStatus.Size = new Size(730, 20);

            btnAddCue.Click += delegate
            {
                string lineTxt = (txtLine.Text ?? "").Trim();
                if (lineTxt.Length == 0) return;
                string st = SubNormTsVtt(txtStart.Text);
                string en = SubNormTsVtt(txtEnd.Text);
                if (!st.Contains(".")) st += ".000";
                if (!en.Contains(".")) en += ".000";
                string cur = (txtEditor.Text ?? "").TrimEnd();
                if (!cur.StartsWith("WEBVTT", StringComparison.OrdinalIgnoreCase)) cur = "WEBVTT\r\n\r\n" + cur;
                txtEditor.Text = cur + Environment.NewLine + Environment.NewLine + st + " --> " + en + Environment.NewLine + lineTxt + Environment.NewLine;
                txtLine.Text = "";
                lblStatus.Text = "Added cue at " + st;
                lblStatus.ForeColor = _cyan;
            };

            CyberPillButton btnAutoGen = CreatePillButton("Auto-Generate", _purple, _textPrimary, 144, 36, 18, _purple);
            btnAutoGen.Location = new Point(20, 520);
            btnAutoGen.Click += delegate
            {
                lblStatus.Text = "Inspecting embedded tracks & running speech recognition...";
                lblStatus.ForeColor = _cyan;
                btnAutoGen.Enabled = false;
                Thread t = new Thread((ThreadStart)delegate
                {
                    Dictionary<string, object> res = GenerateItemSubtitles(item.Id);
                    BeginInvoke((MethodInvoker)delegate
                    {
                        btnAutoGen.Enabled = true;
                        bool ok = res.ContainsKey("ok") && Convert.ToBoolean(res["ok"]);
                        if (ok)
                        {
                            string vttRes = res.ContainsKey("vttContent") && res["vttContent"] != null ? res["vttContent"].ToString() : "";
                            txtEditor.Text = vttRes.Replace("\n", Environment.NewLine);
                            lblHeader.Text = "Active Subtitles: " + (res.ContainsKey("subtitleLabel") ? res["subtitleLabel"] : "Generated");
                            lblHeader.ForeColor = _green;
                            lblStatus.Text = res.ContainsKey("message") ? res["message"].ToString() : "Subtitles generated!";
                            lblStatus.ForeColor = _green;
                            RenderActiveTab();
                        }
                        else
                        {
                            lblStatus.Text = res.ContainsKey("error") ? res["error"].ToString() : "Auto-generation unavailable.";
                            lblStatus.ForeColor = _gold;
                        }
                    });
                });
                t.IsBackground = true;
                t.Start();
            };

            CyberPillButton btnImport = CreatePillButton("Import .SRT/.VTT", _surfaceAlt, _textPrimary, 148, 36, 18, _border);
            btnImport.Location = new Point(172, 520);
            btnImport.Click += delegate
            {
                using (System.Windows.Forms.OpenFileDialog ofd = new System.Windows.Forms.OpenFileDialog())
                {
                    ofd.Filter = "Subtitle Files (*.srt;*.vtt;*.ass;*.txt)|*.srt;*.vtt;*.ass;*.txt|All Files (*.*)|*.*";
                    if (ofd.ShowDialog(dlg) == DialogResult.OK)
                    {
                        string raw = File.ReadAllText(ofd.FileName, Encoding.UTF8);
                        string vtt;
                        string srt;
                        int cnt;
                        NormalizeSubtitleContent(raw, Path.GetExtension(ofd.FileName).TrimStart('.'), out vtt, out srt, out cnt);
                        txtEditor.Text = vtt.Replace("\n", Environment.NewLine);
                        lblStatus.Text = "Loaded " + cnt + " cues from " + Path.GetFileName(ofd.FileName) + ". Click Save Subtitles.";
                        lblStatus.ForeColor = _cyan;
                    }
                }
            };

            CyberPillButton btnSave = CreatePillButton("Save Subtitles", _green, _bg, 152, 36, 18, _green);
            btnSave.Location = new Point(482, 520);
            btnSave.Click += delegate
            {
                Dictionary<string, object> saved = SaveItemSubtitles(item.Id, txtEditor.Text, "auto", "Created Subtitles (VTT)");
                bool ok = saved.ContainsKey("ok") && Convert.ToBoolean(saved["ok"]);
                if (ok)
                {
                    lblStatus.Text = "Saved " + saved["cueCount"] + " cues!";
                    lblStatus.ForeColor = _green;
                    RenderActiveTab();
                    dlg.Close();
                }
                else
                {
                    lblStatus.Text = saved.ContainsKey("error") ? saved["error"].ToString() : "Save failed.";
                    lblStatus.ForeColor = _coral;
                }
            };

            CyberPillButton btnClose = CreatePillButton("Close", _surfaceAlt, _textPrimary, 108, 36, 18, _border);
            btnClose.Location = new Point(642, 520);
            btnClose.Click += delegate { dlg.Close(); };

            dlg.Controls.Add(lblHeader);
            dlg.Controls.Add(lblCueHint);
            dlg.Controls.Add(txtStart);
            dlg.Controls.Add(txtEnd);
            dlg.Controls.Add(txtLine);
            dlg.Controls.Add(btnAddCue);
            dlg.Controls.Add(txtEditor);
            dlg.Controls.Add(lblStatus);
            dlg.Controls.Add(btnAutoGen);
            dlg.Controls.Add(btnImport);
            dlg.Controls.Add(btnSave);
            dlg.Controls.Add(btnClose);
            dlg.ShowDialog(this);
        }

        private void ShowFixMetadataDialog(MediaEntry item)
        {
            if (item == null) return;
            MediaMetadataInfo curMeta = null;
            lock (_syncLock)
            {
                if (_state.MetadataById != null && _state.MetadataById.ContainsKey(item.Id))
                {
                    curMeta = _state.MetadataById[item.Id];
                }
            }

            string parsedTitle;
            int? parsedYear;
            string parsedKind;
            ParseMediaQueryForEntry(item, out parsedTitle, out parsedYear, out parsedKind);

            Form dlg = new Form();
            dlg.Text = "Fix Match / Edit Metadata - " + item.Title;
            dlg.Size = new Size(800, 620);
            dlg.FormBorderStyle = FormBorderStyle.FixedDialog;
            dlg.MaximizeBox = false;
            dlg.MinimizeBox = false;
            dlg.StartPosition = FormStartPosition.CenterParent;
            dlg.BackColor = _bg;
            dlg.ForeColor = _textPrimary;
            if (_appIcon != null) try { dlg.Icon = _appIcon; } catch { }

            Label lblOrigName = new Label();
            lblOrigName.Text = "Source File: " + Path.GetFileName(item.FilePath);
            lblOrigName.Font = new Font("Segoe UI", 9f);
            lblOrigName.ForeColor = _textSecondary;
            lblOrigName.Location = new Point(20, 12);
            lblOrigName.Size = new Size(740, 20);

            CyberPillButton btnTabSearch = CreatePillButton("1. Search IMDb / TMDb", _cyan, _bg, 194, 34, 17, _cyan);
            btnTabSearch.Location = new Point(20, 40);

            CyberPillButton btnTabManual = CreatePillButton("2. Edit Metadata Manually", _surfaceAlt, _textPrimary, 204, 34, 17, _border);
            btnTabManual.Location = new Point(224, 40);

            // Search Panel
            RoundedPanel searchPanel = new RoundedPanel();
            searchPanel.Location = new Point(20, 84);
            searchPanel.Size = new Size(744, 434);
            searchPanel.BackColor = _surface;
            searchPanel.CornerRadius = 18;
            searchPanel.BorderColor = _border;

            Label lblSTitle = MakeLabel("Search Title:", 16, 14, _textSecondary);
            lblSTitle.BackColor = _surface;
            TextBox txtSearchTitle = MakeTextBox(parsedTitle, 16, 36, 260, _surfaceAlt, _textPrimary);

            Label lblSYear = MakeLabel("Year:", 288, 14, _textSecondary);
            lblSYear.BackColor = _surface;
            TextBox txtSearchYear = MakeTextBox(parsedYear.HasValue ? parsedYear.Value.ToString() : "", 288, 36, 70, _surfaceAlt, _textPrimary);

            Label lblSType = MakeLabel("Type:", 370, 14, _textSecondary);
            lblSType.BackColor = _surface;
            ComboBox cmbSearchType = new ComboBox();
            cmbSearchType.Location = new Point(370, 35);
            cmbSearchType.Size = new Size(102, 24);
            cmbSearchType.DropDownStyle = ComboBoxStyle.DropDownList;
            cmbSearchType.BackColor = _surfaceAlt;
            cmbSearchType.ForeColor = _textPrimary;
            cmbSearchType.Items.AddRange(new object[] { "MOVIE", "SERIES", "EPISODE", "GAME" });
            string defaultKindType = parsedKind == "game" ? "GAME" : (parsedKind == "tv" ? "SERIES" : "MOVIE");
            string curEffType = (curMeta != null && !string.IsNullOrEmpty(curMeta.MediaType)) ? curMeta.MediaType : defaultKindType;
            cmbSearchType.SelectedItem = cmbSearchType.Items.Contains(curEffType) ? curEffType : "MOVIE";

            Label lblSExtId = MakeLabel("IMDb / TMDb ID:", 484, 14, _textSecondary);
            lblSExtId.BackColor = _surface;
            TextBox txtSearchExtId = MakeTextBox("", 484, 36, 114, _surfaceAlt, _textPrimary);

            CyberPillButton btnRunSearch = CreatePillButton("Search", _green, _bg, 120, 32, 16, _green);
            btnRunSearch.Location = new Point(608, 30);

            Label lblSearchStatus = new Label();
            lblSearchStatus.Text = "IMDb works without keys! Enter a title or ID (e.g. tt0133093) and click Search.";
            lblSearchStatus.Font = new Font("Segoe UI", 8.5f);
            lblSearchStatus.ForeColor = _cyan;
            lblSearchStatus.BackColor = _surface;
            lblSearchStatus.Location = new Point(16, 70);
            lblSearchStatus.Size = new Size(710, 20);

            FlowLayoutPanel candList = new FlowLayoutPanel();
            candList.Location = new Point(16, 96);
            candList.Size = new Size(712, 324);
            candList.AutoScroll = true;
            candList.FlowDirection = FlowDirection.TopDown;
            candList.WrapContents = false;
            candList.BackColor = _bg;

            searchPanel.Controls.Add(lblSTitle);
            searchPanel.Controls.Add(txtSearchTitle);
            searchPanel.Controls.Add(lblSYear);
            searchPanel.Controls.Add(txtSearchYear);
            searchPanel.Controls.Add(lblSType);
            searchPanel.Controls.Add(cmbSearchType);
            searchPanel.Controls.Add(lblSExtId);
            searchPanel.Controls.Add(txtSearchExtId);
            searchPanel.Controls.Add(btnRunSearch);
            searchPanel.Controls.Add(lblSearchStatus);
            searchPanel.Controls.Add(candList);

            // Manual Edit Panel
            RoundedPanel manualPanel = new RoundedPanel();
            manualPanel.Location = new Point(20, 84);
            manualPanel.Size = new Size(744, 434);
            manualPanel.BackColor = _surface;
            manualPanel.CornerRadius = 18;
            manualPanel.BorderColor = _border;
            manualPanel.Visible = false;

            Label mLTitle = MakeLabel("Title:", 18, 16, _textSecondary);
            mLTitle.BackColor = _surface;
            TextBox mTxtTitle = MakeTextBox((curMeta != null && !string.IsNullOrEmpty(curMeta.Title)) ? curMeta.Title : item.Title, 18, 36, 330, _surfaceAlt, _textPrimary);

            Label mLType = MakeLabel("Media Type:", 364, 16, _textSecondary);
            mLType.BackColor = _surface;
            ComboBox mCmbType = new ComboBox();
            mCmbType.Location = new Point(364, 35);
            mCmbType.Size = new Size(120, 24);
            mCmbType.DropDownStyle = ComboBoxStyle.DropDownList;
            mCmbType.BackColor = _surfaceAlt;
            mCmbType.ForeColor = _textPrimary;
            mCmbType.Items.AddRange(new object[] { "MOVIE", "SERIES", "EPISODE", "GAME", "VIDEO" });
            mCmbType.SelectedItem = mCmbType.Items.Contains(curEffType) ? curEffType : "MOVIE";

            Label mLYear = MakeLabel("Year:", 500, 16, _textSecondary);
            mLYear.BackColor = _surface;
            TextBox mTxtYear = MakeTextBox((curMeta != null && curMeta.ReleaseYear.HasValue) ? curMeta.ReleaseYear.Value.ToString() : (item.ReleaseYear.HasValue ? item.ReleaseYear.Value.ToString() : ""), 500, 36, 90, _surfaceAlt, _textPrimary);

            Label mLRate = MakeLabel("Rating (0-10):", 606, 16, _textSecondary);
            mLRate.BackColor = _surface;
            TextBox mTxtRating = MakeTextBox((curMeta != null && curMeta.CommunityRating.HasValue) ? curMeta.CommunityRating.Value.ToString(System.Globalization.CultureInfo.InvariantCulture) : "", 606, 36, 114, _surfaceAlt, _textPrimary);

            Label mLPoster = MakeLabel("Poster URL:", 18, 72, _textSecondary);
            mLPoster.BackColor = _surface;
            TextBox mTxtPoster = MakeTextBox(curMeta != null ? (curMeta.PosterUrl ?? "") : "", 18, 92, 344, _surfaceAlt, _textPrimary);

            Label mLBackdrop = MakeLabel("Backdrop URL:", 378, 72, _textSecondary);
            mLBackdrop.BackColor = _surface;
            TextBox mTxtBackdrop = MakeTextBox(curMeta != null ? (curMeta.BackdropUrl ?? "") : "", 378, 92, 342, _surfaceAlt, _textPrimary);

            Label mLDir = MakeLabel("Director:", 18, 128, _textSecondary);
            mLDir.BackColor = _surface;
            TextBox mTxtDir = MakeTextBox(curMeta != null ? (curMeta.Director ?? "") : "", 18, 148, 220, _surfaceAlt, _textPrimary);

            Label mLGen = MakeLabel("Genres (comma-separated):", 254, 128, _textSecondary);
            mLGen.BackColor = _surface;
            TextBox mTxtGen = MakeTextBox((curMeta != null && curMeta.Genres != null) ? string.Join(", ", curMeta.Genres.ToArray()) : "", 254, 148, 336, _surfaceAlt, _textPrimary);

            Label mLCert = MakeLabel("Content Rating:", 606, 128, _textSecondary);
            mLCert.BackColor = _surface;
            ComboBox mCmbCert = new ComboBox();
            mCmbCert.Location = new Point(606, 147);
            mCmbCert.Size = new Size(114, 24);
            mCmbCert.DropDownStyle = ComboBoxStyle.DropDownList;
            mCmbCert.BackColor = _surfaceAlt;
            mCmbCert.ForeColor = _textPrimary;
            mCmbCert.Items.AddRange(new object[] { "Unrated", "G", "PG", "PG-13", "R", "NC-17" });
            string curCertVal = curMeta != null ? NormalizeContentRating(curMeta.ContentRating) : "";
            mCmbCert.SelectedItem = (!string.IsNullOrEmpty(curCertVal) && mCmbCert.Items.Contains(curCertVal)) ? curCertVal : "Unrated";

            Label mLCast = MakeLabel("Cast (comma-separated):", 18, 184, _textSecondary);
            mLCast.BackColor = _surface;
            TextBox mTxtCast = MakeTextBox((curMeta != null && curMeta.Cast != null) ? string.Join(", ", curMeta.Cast.ToArray()) : "", 18, 204, 702, _surfaceAlt, _textPrimary);

            Label mLPlot = MakeLabel("Plot Overview:", 18, 240, _textSecondary);
            mLPlot.BackColor = _surface;
            TextBox mTxtPlot = new TextBox();
            mTxtPlot.Location = new Point(18, 260);
            mTxtPlot.Size = new Size(702, 112);
            mTxtPlot.Multiline = true;
            mTxtPlot.ScrollBars = ScrollBars.Vertical;
            mTxtPlot.BackColor = _surfaceAlt;
            mTxtPlot.ForeColor = _textPrimary;
            mTxtPlot.BorderStyle = BorderStyle.FixedSingle;
            mTxtPlot.Text = curMeta != null ? (curMeta.Overview ?? "") : "";

            CyberPillButton btnSaveManual = CreatePillButton("Save Manual Metadata", _green, _bg, 204, 36, 18, _green);
            btnSaveManual.Location = new Point(516, 384);
            btnSaveManual.Click += delegate
            {
                Dictionary<string, object> p = new Dictionary<string, object>();
                p["title"] = mTxtTitle.Text.Trim();
                p["mediaType"] = mCmbType.SelectedItem != null ? mCmbType.SelectedItem.ToString() : "MOVIE";
                p["releaseYear"] = mTxtYear.Text.Trim();
                p["communityRating"] = mTxtRating.Text.Trim();
                string selCert = mCmbCert.SelectedItem != null ? mCmbCert.SelectedItem.ToString() : "";
                p["contentRating"] = selCert == "Unrated" ? "" : selCert;
                p["posterUrl"] = mTxtPoster.Text.Trim();
                p["backdropUrl"] = mTxtBackdrop.Text.Trim();
                p["director"] = mTxtDir.Text.Trim();
                p["genres"] = mTxtGen.Text.Trim();
                p["cast"] = mTxtCast.Text.Trim();
                p["overview"] = mTxtPlot.Text.Trim();
                p["providerName"] = "Manual Edit";
                ApplyItemMetadata(item.Id, p, true);
                RenderActiveTab();
                dlg.Close();
            };

            manualPanel.Controls.Add(mLTitle);
            manualPanel.Controls.Add(mTxtTitle);
            manualPanel.Controls.Add(mLType);
            manualPanel.Controls.Add(mCmbType);
            manualPanel.Controls.Add(mLYear);
            manualPanel.Controls.Add(mTxtYear);
            manualPanel.Controls.Add(mLRate);
            manualPanel.Controls.Add(mTxtRating);
            manualPanel.Controls.Add(mLPoster);
            manualPanel.Controls.Add(mTxtPoster);
            manualPanel.Controls.Add(mLBackdrop);
            manualPanel.Controls.Add(mTxtBackdrop);
            manualPanel.Controls.Add(mLDir);
            manualPanel.Controls.Add(mTxtDir);
            manualPanel.Controls.Add(mLGen);
            manualPanel.Controls.Add(mTxtGen);
            manualPanel.Controls.Add(mLCert);
            manualPanel.Controls.Add(mCmbCert);
            manualPanel.Controls.Add(mLCast);
            manualPanel.Controls.Add(mTxtCast);
            manualPanel.Controls.Add(mLPlot);
            manualPanel.Controls.Add(mTxtPlot);
            manualPanel.Controls.Add(btnSaveManual);

            btnTabSearch.Click += delegate
            {
                searchPanel.Visible = true;
                manualPanel.Visible = false;
                btnTabSearch.BackColor = _cyan;
                btnTabSearch.ForeColor = _bg;
                btnTabManual.BackColor = _surfaceAlt;
                btnTabManual.ForeColor = _textPrimary;
            };
            btnTabManual.Click += delegate
            {
                searchPanel.Visible = false;
                manualPanel.Visible = true;
                btnTabManual.BackColor = _cyan;
                btnTabManual.ForeColor = _bg;
                btnTabSearch.BackColor = _surfaceAlt;
                btnTabSearch.ForeColor = _textPrimary;
            };

            btnRunSearch.Click += delegate
            {
                string qT = txtSearchTitle.Text.Trim();
                int? qY = null;
                int yParsed;
                if (int.TryParse(txtSearchYear.Text.Trim(), out yParsed)) qY = yParsed;
                string qType = cmbSearchType.SelectedItem != null ? cmbSearchType.SelectedItem.ToString() : "MOVIE";
                string rawExt = txtSearchExtId.Text.Trim();
                string qImdb = rawExt.StartsWith("tt", StringComparison.OrdinalIgnoreCase) ? rawExt : "";
                string qTmdb = string.IsNullOrEmpty(qImdb) ? rawExt : "";

                lblSearchStatus.Text = "Searching IMDb / TMDb / OMDb...";
                candList.Controls.Clear();

                Thread st = new Thread((ThreadStart)delegate
                {
                    bool pConf;
                    List<Dictionary<string, object>> cands = SearchPrivateMetadataCandidates(qT, qY, qType, qImdb, qTmdb, out pConf);
                    try
                    {
                        if (!dlg.IsDisposed && dlg.IsHandleCreated)
                        {
                            dlg.BeginInvoke((System.Action)delegate
                            {
                                if (dlg.IsDisposed) return;
                                candList.Controls.Clear();
                                if (cands.Count == 0)
                                {
                                    lblSearchStatus.Text = "No matching titles found. Try simplifying the title or clearing the year.";
                                    return;
                                }
                                lblSearchStatus.Text = "Found " + cands.Count + " candidates. Click 'Use Match' on the right one:";
                                foreach (Dictionary<string, object> candDict in cands)
                                {
                                    Dictionary<string, object> capturedCand = candDict;
                                    RoundedPanel row = new RoundedPanel();
                                    row.Size = new Size(684, 92);
                                    row.Margin = new Padding(4);
                                    row.BackColor = _surfaceAlt;
                                    row.CornerRadius = 14;
                                    row.BorderColor = _border;

                                    string cTitleStr = capturedCand.ContainsKey("title") ? Convert.ToString(capturedCand["title"] ?? "") : "";
                                    string cProvStr = capturedCand.ContainsKey("providerName") ? Convert.ToString(capturedCand["providerName"] ?? "") : "";
                                    string cTypeStr = capturedCand.ContainsKey("mediaType") ? Convert.ToString(capturedCand["mediaType"] ?? "") : "";
                                    string cYearStr = (capturedCand.ContainsKey("releaseYear") && capturedCand["releaseYear"] != null) ? capturedCand["releaseYear"].ToString() : "";
                                    string cPlotStr = capturedCand.ContainsKey("overview") ? Convert.ToString(capturedCand["overview"] ?? "") : "";

                                    Label rTitle = new Label();
                                    rTitle.Text = cTitleStr + (string.IsNullOrEmpty(cYearStr) ? "" : " (" + cYearStr + ")") + "  [" + cProvStr + " | " + cTypeStr + "]";
                                    rTitle.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
                                    rTitle.ForeColor = _textPrimary;
                                    rTitle.BackColor = _surfaceAlt;
                                    rTitle.Location = new Point(14, 10);
                                    rTitle.Size = new Size(520, 22);

                                    Label rPlot = new Label();
                                    rPlot.Text = string.IsNullOrEmpty(cPlotStr) ? "Click Use Match to fetch complete cast, plot, and poster." : cPlotStr;
                                    rPlot.Font = new Font("Segoe UI", 8.5f);
                                    rPlot.ForeColor = _textSecondary;
                                    rPlot.BackColor = _surfaceAlt;
                                    rPlot.Location = new Point(14, 34);
                                    rPlot.Size = new Size(520, 48);

                                    CyberPillButton btnUseMatch = CreatePillButton("Use Match", _green, _bg, 122, 34, 17, _green);
                                    btnUseMatch.Location = new Point(548, 28);
                                    btnUseMatch.Click += delegate
                                    {
                                        Dictionary<string, object> apPayload = new Dictionary<string, object>(capturedCand);
                                        apPayload["fetchFullDetails"] = true;
                                        ApplyItemMetadata(item.Id, apPayload, true);
                                        RenderActiveTab();
                                        dlg.Close();
                                    };

                                    row.Controls.Add(rTitle);
                                    row.Controls.Add(rPlot);
                                    row.Controls.Add(btnUseMatch);
                                    candList.Controls.Add(row);
                                }
                            });
                        }
                    }
                    catch { }
                });
                st.IsBackground = true;
                st.Start();
            };

            CyberPillButton btnResetAuto = CreatePillButton("Reset to Auto", _surfaceAlt, Color.FromArgb(248, 113, 113), 144, 36, 18, _border);
            btnResetAuto.Location = new Point(20, 530);
            btnResetAuto.Click += delegate
            {
                ResetItemMetadata(item.Id);
                RenderActiveTab();
                dlg.Close();
            };

            CyberPillButton btnCancel = CreatePillButton("Cancel", _surfaceAlt, _textPrimary, 110, 36, 18, _border);
            btnCancel.Location = new Point(654, 530);
            btnCancel.Click += delegate { dlg.Close(); };

            dlg.Controls.Add(lblOrigName);
            dlg.Controls.Add(btnTabSearch);
            dlg.Controls.Add(btnTabManual);
            dlg.Controls.Add(searchPanel);
            dlg.Controls.Add(manualPanel);
            dlg.Controls.Add(btnResetAuto);
            dlg.Controls.Add(btnCancel);
            dlg.ShowDialog(this);
        }

        private static string CleanOmdbStr(Dictionary<string, object> dict, string key)
        {
            if (dict == null || !dict.ContainsKey(key) || dict[key] == null) return "";
            string s = dict[key].ToString().Trim();
            return string.Equals(s, "N/A", StringComparison.OrdinalIgnoreCase) ? "" : s;
        }

        private void ServeFileWithRange(HttpListenerRequest req, HttpListenerResponse res, string filePath, bool headOnly)
        {
            FileInfo info = new FileInfo(filePath);
            long totalLen = info.Length;
            string mime = GetMimeType(info.Extension);
            res.ContentType = mime;
            res.AddHeader("Access-Control-Allow-Origin", "*");
            res.AddHeader("Accept-Ranges", "bytes");

            long start = 0;
            long end = totalLen - 1;
            string rangeHeader = req.Headers["Range"];
            bool isPartial = false;

            if (!string.IsNullOrEmpty(rangeHeader) && rangeHeader.StartsWith("bytes=", StringComparison.OrdinalIgnoreCase))
            {
                string spec = rangeHeader.Substring(6).Trim();
                int dash = spec.IndexOf('-');
                if (dash >= 0)
                {
                    string startStr = spec.Substring(0, dash).Trim();
                    string endStr = spec.Substring(dash + 1).Trim();
                    long parsedStart;
                    long parsedEnd;
                    if (long.TryParse(startStr, out parsedStart))
                    {
                        start = Math.Max(0, parsedStart);
                        end = long.TryParse(endStr, out parsedEnd) ? Math.Min(totalLen - 1, parsedEnd) : totalLen - 1;
                        isPartial = true;
                    }
                    else if (long.TryParse(endStr, out parsedEnd))
                    {
                        start = Math.Max(0, totalLen - parsedEnd);
                        end = totalLen - 1;
                        isPartial = true;
                    }
                }
            }

            if (start > end || start >= totalLen)
            {
                res.StatusCode = 416;
                res.AddHeader("Content-Range", string.Format("bytes */{0}", totalLen));
                res.Close();
                return;
            }

            long contentLen = (end - start) + 1;
            res.StatusCode = isPartial ? 206 : 200;
            if (isPartial)
            {
                res.AddHeader("Content-Range", string.Format("bytes {0}-{1}/{2}", start, end, totalLen));
            }
            res.ContentLength64 = contentLen;

            if (headOnly)
            {
                res.Close();
                return;
            }

            byte[] buffer = new byte[64 * 1024];
            using (FileStream fs = new FileStream(filePath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
            {
                fs.Seek(start, SeekOrigin.Begin);
                long remaining = contentLen;
                while (remaining > 0 && _isRunning)
                {
                    int toRead = (int)Math.Min(buffer.Length, remaining);
                    int read = fs.Read(buffer, 0, toRead);
                    if (read <= 0) break;
                    res.OutputStream.Write(buffer, 0, read);
                    remaining -= read;
                }
            }
            res.OutputStream.Flush();
            res.Close();
        }

        private static void FindLocalArtwork(string filePath, out string posterPath, out string backdropPath)
        {
            posterPath = null;
            backdropPath = null;
            string dir = Path.GetDirectoryName(filePath);
            if (string.IsNullOrEmpty(dir)) return;
            string stem = Path.GetFileNameWithoutExtension(filePath);

            string[] posterCandidates = new string[]
            {
                stem + ".jpg", stem + ".png", stem + "-poster.jpg", stem + "-poster.png",
                "poster.jpg", "poster.png", "cover.jpg", "cover.png", "folder.jpg", "folder.png", "album.jpg", "front.jpg"
            };
            foreach (string c in posterCandidates)
            {
                string full = Path.Combine(dir, c);
                if (File.Exists(full)) { posterPath = full; break; }
            }
            if (posterPath == null)
            {
                DirectoryInfo parent = Directory.GetParent(dir);
                if (parent != null)
                {
                    foreach (string c in new string[] { "poster.jpg", "poster.png", "cover.jpg", "folder.jpg" })
                    {
                        string full = Path.Combine(parent.FullName, c);
                        if (File.Exists(full)) { posterPath = full; break; }
                    }
                }
            }

            string[] backdropCandidates = new string[]
            {
                stem + "-fanart.jpg", stem + "-backdrop.jpg", "backdrop.jpg", "backdrop.png", "fanart.jpg", "fanart.png"
            };
            foreach (string c in backdropCandidates)
            {
                string full = Path.Combine(dir, c);
                if (File.Exists(full)) { backdropPath = full; break; }
            }
        }

        private void RescanLibrary()
        {
            List<string> foldersSnapshot;
            lock (_syncLock)
            {
                foldersSnapshot = new List<string>(_state.Folders);
            }

            List<MediaEntry> scanned = new List<MediaEntry>();
            Dictionary<string, MediaEntry> byId = new Dictionary<string, MediaEntry>();

            foreach (string folder in foldersSnapshot)
            {
                if (string.IsNullOrEmpty(folder) || !Directory.Exists(folder)) continue;
                try
                {
                    string[] files = Directory.GetFiles(folder, "*.*", SearchOption.AllDirectories);
                    Array.Sort(files, StringComparer.OrdinalIgnoreCase);
                    foreach (string file in files)
                    {
                        string ext = Path.GetExtension(file);
                        bool isVideo = VideoExtensions.Contains(ext);
                        bool isAudio = AudioExtensions.Contains(ext);
                        bool isRomFile = RomExtensions.Contains(ext);
                        if (!isVideo && !isAudio && !isRomFile) continue;

                        string romSystem = "";
                        string romBadge = "";
                        string romInnerName = "";
                        if (isRomFile)
                        {
                            if (!InspectRomFile(file, out romSystem, out romBadge, out romInnerName))
                            {
                                continue;
                            }
                        }

                        FileInfo fi = new FileInfo(file);
                        string id = ComputeShortHash(file);
                        if (byId.ContainsKey(id)) continue;

                        string rawName = Path.GetFileNameWithoutExtension(file);
                        int? year = null;
                        Match yearMatch = Regex.Match(rawName, @"\((\d{4})\)");
                        if (yearMatch.Success)
                        {
                            int y;
                            if (int.TryParse(yearMatch.Groups[1].Value, out y)) year = y;
                        }

                        string seriesName = null;
                        int? season = null;
                        int? episode = null;
                        string mediaType = isRomFile ? "GAME" : (isAudio ? "AUDIO" : "VIDEO");
                        string cleanTitle = Regex.Replace(rawName, @"[._]+", " ").Trim();

                        string lowerPath = file.ToLowerInvariant();
                        bool isGameItem = isRomFile || (isVideo && (
                            lowerPath.Contains(@"\games\") || lowerPath.Contains(@"\game\") ||
                            lowerPath.Contains(@"\videogames\") || lowerPath.Contains(@"\video games\") ||
                            lowerPath.Contains(@"\gameplay\") || lowerPath.Contains(@"\roms\") ||
                            Regex.IsMatch(rawName, @"(?i)[\[(]game[\])]")
                        ));

                        if (isGameItem)
                        {
                            mediaType = "GAME";
                            string strippedGame = CleanMediaFragment(rawName);
                            if (!string.IsNullOrEmpty(strippedGame)) cleanTitle = strippedGame;
                        }
                        else if (isVideo)
                        {
                            Match epMatch = Regex.Match(rawName, @"^(.*?)[.\s_-]+[Ss](\d{1,2})\s*[Ee](\d{1,3})(?:[.\s_-]*(.*))?$");
                            if (!epMatch.Success)
                            {
                                epMatch = Regex.Match(rawName, @"^(.*?)[.\s_-]+(\d{1,2})[xX](\d{1,3})(?:[.\s_-]*(.*))?$");
                            }
                            if (epMatch.Success)
                            {
                                mediaType = "EPISODE";
                                seriesName = CleanMediaFragment(epMatch.Groups[1].Value);
                                if (string.IsNullOrEmpty(seriesName) && fi.Directory != null)
                                {
                                    string pName = fi.Directory.Name;
                                    Match sDirM = Regex.Match(pName.Trim(), @"(?i)^(?:season|series|staffel|s)[\s._-]*0*(\d{1,2})$");
                                    if (sDirM.Success && fi.Directory.Parent != null)
                                    {
                                        seriesName = CleanMediaFragment(fi.Directory.Parent.Name);
                                    }
                                    else if (!Regex.IsMatch(pName, @"(?i)^(tv|shows|tv shows|series|anime)$"))
                                    {
                                        seriesName = CleanMediaFragment(pName);
                                    }
                                }
                                season = int.Parse(epMatch.Groups[2].Value);
                                episode = int.Parse(epMatch.Groups[3].Value);
                                string epRest = CleanMediaFragment(epMatch.Groups[4].Success ? epMatch.Groups[4].Value : "");
                                cleanTitle = !string.IsNullOrEmpty(epRest) ? epRest : ("Episode " + episode.Value);
                            }
                            else
                            {
                                // Folder-based structure: Show Name\Season 1\01 - Episode Name.mkv
                                bool matchedFolderSeason = false;
                                DirectoryInfo dirCur = fi.Directory;
                                int depth = 0;
                                while (dirCur != null && depth < 3)
                                {
                                    Match sDirMatch = Regex.Match(dirCur.Name.Trim(), @"(?i)^(?:season|series|staffel|s)[\s._-]*0*(\d{1,2})$");
                                    if (sDirMatch.Success)
                                    {
                                        matchedFolderSeason = true;
                                        season = int.Parse(sDirMatch.Groups[1].Value);
                                        if (dirCur.Parent != null)
                                        {
                                            string candShow = CleanMediaFragment(dirCur.Parent.Name);
                                            if (!Regex.IsMatch(candShow, @"(?i)^(tv|shows|tv shows|series|anime)$"))
                                            {
                                                seriesName = candShow;
                                            }
                                            else if (dirCur.Parent.Parent != null)
                                            {
                                                seriesName = CleanMediaFragment(dirCur.Parent.Parent.Name);
                                            }
                                        }
                                        Match epNumMatch = Regex.Match(rawName.Trim(), @"^(?:[Ee](?:p(?:isode)?)?[\s._-]*)?0*(\d{1,3})(?:[\s._-]+(.*))?$");
                                        if (epNumMatch.Success)
                                        {
                                            episode = int.Parse(epNumMatch.Groups[1].Value);
                                            string epRest2 = CleanMediaFragment(epNumMatch.Groups[2].Success ? epNumMatch.Groups[2].Value : "");
                                            cleanTitle = !string.IsNullOrEmpty(epRest2) ? epRest2 : ("Episode " + episode.Value);
                                        }
                                        else
                                        {
                                            string fClean = CleanMediaFragment(rawName);
                                            if (!string.IsNullOrEmpty(fClean)) cleanTitle = fClean;
                                        }
                                        mediaType = "EPISODE";
                                        break;
                                    }
                                    if (string.Equals(dirCur.FullName.TrimEnd('\\'), folder.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase)) break;
                                    dirCur = dirCur.Parent;
                                    depth++;
                                }

                                if (!matchedFolderSeason)
                                {
                                    if (lowerPath.Contains(@"\tv\") || lowerPath.Contains(@"\shows\") || lowerPath.Contains(@"\series\") || lowerPath.Contains(@"\anime\"))
                                    {
                                        mediaType = "SERIES";
                                    }
                                    else
                                    {
                                        mediaType = "MOVIE";
                                    }
                                }
                            }
                        }

                        string parentName = fi.Directory != null ? fi.Directory.Name : "Windows PC";
                        string posterPath;
                        string backdropPath;
                        FindLocalArtwork(file, out posterPath, out backdropPath);
                        string romSubtitle = isRomFile ? (romSystem == "nes" ? "Nintendo NES" : "Super Nintendo SNES") : "";

                        MediaEntry entry = new MediaEntry
                        {
                            Id = id,
                            FilePath = file,
                            PosterPath = posterPath ?? "",
                            BackdropPath = backdropPath ?? "",
                            Title = cleanTitle,
                            Subtitle = !string.IsNullOrEmpty(romSubtitle) ? romSubtitle : (!string.IsNullOrEmpty(seriesName) ? seriesName : parentName),
                            MediaType = mediaType,
                            RomSystem = romSystem,
                            CodecBadge = isRomFile ? romBadge : ext.TrimStart('.').ToUpperInvariant(),
                            ReleaseYear = year,
                            SeriesName = seriesName,
                            SeasonNumber = season,
                            EpisodeNumber = episode,
                            FileSizeBytes = fi.Length,
                            AddedAt = ToUnixMs(fi.LastWriteTimeUtc)
                        };
                        scanned.Add(entry);
                        byId[id] = entry;
                    }
                }
                catch (Exception ex)
                {
                    AppendLog("Scan warning (" + folder + "): " + ex.Message);
                }
            }

            lock (_syncLock)
            {
                _catalog = scanned;
                _catalogById = byId;
            }
            RunOnUi(delegate
            {
                if (_lblMediaCount != null) _lblMediaCount.Text = scanned.Count + " items";
                UpdateSidebarCounts();
                if (_libraryPage != null && _libraryPage.Visible) RenderActiveTab();
            });
            AppendLog("Library scan complete: " + scanned.Count + " playable files found.");
            TriggerBackgroundEnrichment(false);
        }

        private static readonly DateTime UnixEpochUtc = new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc);

        private static long ToUnixMs(DateTime utcTime)
        {
            return (long)(utcTime.ToUniversalTime() - UnixEpochUtc).TotalMilliseconds;
        }

        private static string ComputeShortHash(string input)
        {
            using (SHA256 sha = SHA256.Create())
            {
                byte[] bytes = sha.ComputeHash(Encoding.UTF8.GetBytes(input.ToLowerInvariant()));
                StringBuilder sb = new StringBuilder(16);
                for (int i = 0; i < 8; i++) sb.Append(bytes[i].ToString("x2"));
                return sb.ToString();
            }
        }

        private static bool InspectRomFile(string filePath, out string romSystem, out string romBadge, out string romEntryName)
        {
            romSystem = "";
            romBadge = "";
            romEntryName = "";
            if (string.IsNullOrEmpty(filePath) || !File.Exists(filePath)) return false;
            string ext = (Path.GetExtension(filePath) ?? "").ToLowerInvariant();
            if (ext == ".nes")
            {
                romSystem = "nes";
                romBadge = "NES";
                romEntryName = Path.GetFileName(filePath);
                return true;
            }
            if (ext == ".sfc" || ext == ".smc")
            {
                romSystem = "snes";
                romBadge = "SNES";
                romEntryName = Path.GetFileName(filePath);
                return true;
            }
            if (ext == ".zip")
            {
                try
                {
                    using (FileStream fs = new FileStream(filePath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                    {
                        uint dummyMethod, dummyComp, dummyUncomp;
                        long dummyOffset;
                        return FindZipRomEntry(fs, out romEntryName, out romSystem, out romBadge, out dummyMethod, out dummyComp, out dummyUncomp, out dummyOffset);
                    }
                }
                catch
                {
                    return false;
                }
            }
            return false;
        }

        private static byte[] ExtractRomBytes(string filePath, out string romEntryName, out string romSystem)
        {
            romEntryName = "";
            romSystem = "";
            if (string.IsNullOrEmpty(filePath) || !File.Exists(filePath)) return null;
            string ext = (Path.GetExtension(filePath) ?? "").ToLowerInvariant();
            if (ext == ".nes" || ext == ".sfc" || ext == ".smc")
            {
                romSystem = (ext == ".nes") ? "nes" : "snes";
                romEntryName = Path.GetFileName(filePath);
                return File.ReadAllBytes(filePath);
            }
            if (ext == ".zip")
            {
                try
                {
                    using (FileStream fs = new FileStream(filePath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                    {
                        string badge;
                        uint method, compSize, uncompSize;
                        long localOffset;
                        if (!FindZipRomEntry(fs, out romEntryName, out romSystem, out badge, out method, out compSize, out uncompSize, out localOffset))
                        {
                            return null;
                        }
                        if (localOffset < 0 || localOffset + 30 > fs.Length) return null;
                        fs.Seek(localOffset, SeekOrigin.Begin);
                        BinaryReader br = new BinaryReader(fs, Encoding.UTF8);
                        uint sig = br.ReadUInt32();
                        if (sig != 0x04034B50) return null;
                        br.ReadBytes(22);
                        ushort nameLen = br.ReadUInt16();
                        ushort extraLen = br.ReadUInt16();
                        long dataStart = localOffset + 30L + nameLen + extraLen;
                        if (dataStart < 0 || dataStart + compSize > fs.Length) return null;
                        fs.Seek(dataStart, SeekOrigin.Begin);
                        byte[] compressedData = new byte[compSize];
                        int totalRead = 0;
                        while (totalRead < (int)compSize)
                        {
                            int n = fs.Read(compressedData, totalRead, (int)compSize - totalRead);
                            if (n <= 0) break;
                            totalRead += n;
                        }
                        if (method == 0)
                        {
                            return compressedData;
                        }
                        if (method == 8)
                        {
                            using (MemoryStream cms = new MemoryStream(compressedData))
                            using (DeflateStream ds = new DeflateStream(cms, CompressionMode.Decompress))
                            using (MemoryStream outMs = new MemoryStream())
                            {
                                ds.CopyTo(outMs);
                                return outMs.ToArray();
                            }
                        }
                    }
                }
                catch { }
            }
            return null;
        }

        private static bool FindZipRomEntry(
            Stream fs,
            out string romEntryName,
            out string romSystem,
            out string romBadge,
            out uint compMethod,
            out uint compSize,
            out uint uncompSize,
            out long localHeaderOffset)
        {
            romEntryName = "";
            romSystem = "";
            romBadge = "";
            compMethod = 0;
            compSize = 0;
            uncompSize = 0;
            localHeaderOffset = -1;

            long len = fs.Length;
            if (len < 22) return false;
            int searchLen = (int)Math.Min(65557L, len);
            byte[] tail = new byte[searchLen];
            fs.Seek(len - searchLen, SeekOrigin.Begin);
            fs.Read(tail, 0, searchLen);

            int eocdPos = -1;
            for (int i = searchLen - 22; i >= 0; i--)
            {
                if (tail[i] == 0x50 && tail[i + 1] == 0x4B && tail[i + 2] == 0x05 && tail[i + 3] == 0x06)
                {
                    eocdPos = i;
                    break;
                }
            }
            if (eocdPos < 0) return false;

            uint cdOffset = BitConverter.ToUInt32(tail, eocdPos + 16);
            ushort entryCount = BitConverter.ToUInt16(tail, eocdPos + 10);
            if (cdOffset >= (uint)len) return false;

            fs.Seek(cdOffset, SeekOrigin.Begin);
            BinaryReader br = new BinaryReader(fs, Encoding.UTF8);
            for (int idx = 0; idx < entryCount && fs.Position + 46 <= len; idx++)
            {
                uint sig = br.ReadUInt32();
                if (sig != 0x02014B50) break;
                br.ReadBytes(6);
                ushort method = br.ReadUInt16();
                br.ReadBytes(8);
                uint cSize = br.ReadUInt32();
                uint uSize = br.ReadUInt32();
                ushort nLen = br.ReadUInt16();
                ushort xLen = br.ReadUInt16();
                ushort cLen = br.ReadUInt16();
                br.ReadBytes(8);
                uint lOffset = br.ReadUInt32();
                byte[] nameBytes = br.ReadBytes(nLen);
                br.ReadBytes(xLen + cLen);

                string eName = Encoding.UTF8.GetString(nameBytes);
                if (string.IsNullOrEmpty(eName) || eName.EndsWith("/") || eName.StartsWith("__MACOSX/", StringComparison.OrdinalIgnoreCase)) continue;
                string fName = Path.GetFileName(eName);
                if (string.IsNullOrEmpty(fName) || fName.StartsWith(".")) continue;
                string fExt = (Path.GetExtension(fName) ?? "").ToLowerInvariant();
                if (fExt == ".nes" || fExt == ".sfc" || fExt == ".smc")
                {
                    romEntryName = fName;
                    romSystem = (fExt == ".nes") ? "nes" : "snes";
                    romBadge = (fExt == ".nes") ? "NES" : "SNES";
                    compMethod = method;
                    compSize = cSize;
                    uncompSize = uSize;
                    localHeaderOffset = lOffset;
                    return true;
                }
            }
            return false;
        }

        private static string GetMimeType(string ext)
        {
            switch (ext.ToLowerInvariant())
            {
                case ".mp4":
                case ".m4v": return "video/mp4";
                case ".mkv": return "video/x-matroska";
                case ".webm": return "video/webm";
                case ".mov": return "video/quicktime";
                case ".avi": return "video/x-msvideo";
                case ".ts": return "video/mp2t";
                case ".ogv": return "video/ogg";
                case ".mp3": return "audio/mpeg";
                case ".flac": return "audio/flac";
                case ".wav": return "audio/wav";
                case ".m4a":
                case ".aac": return "audio/mp4";
                case ".ogg": return "audio/ogg";
                case ".opus": return "audio/opus";
                case ".zip": return "application/zip";
                case ".nes":
                case ".sfc":
                case ".smc": return "application/octet-stream";
                case ".jpg":
                case ".jpeg": return "image/jpeg";
                case ".png": return "image/png";
                case ".webp": return "image/webp";
                default: return "application/octet-stream";
            }
        }

        private static bool IsTailscaleIpv4(string ip)
        {
            if (string.IsNullOrEmpty(ip)) return false;
            string[] parts = ip.Trim().Split('.');
            if (parts.Length != 4) return false;
            int o1;
            int o2;
            int o3;
            int o4;
            if (!int.TryParse(parts[0], out o1) || !int.TryParse(parts[1], out o2) ||
                !int.TryParse(parts[2], out o3) || !int.TryParse(parts[3], out o4))
            {
                return false;
            }
            if (o3 < 0 || o3 > 255 || o4 < 0 || o4 > 255) return false;
            return o1 == 100 && o2 >= 64 && o2 <= 127;
        }

        private string GetLanUrl()
        {
            List<string> ips = GetAllLocalIpv4Addresses();
            string ip = ips.Count > 0 ? ips[0] : "127.0.0.1";
            return string.Format("{0}://{1}:{2}", GetActiveScheme(), ip, _state.Port);
        }

        private string GetTailscaleUrl()
        {
            string tsIp;
            int port;
            lock (_syncLock)
            {
                tsIp = _tailscaleIpv4 ?? "";
                port = _state.Port;
            }
            if (string.IsNullOrEmpty(tsIp)) return "";
            return string.Format("{0}://{1}:{2}", GetActiveScheme(), tsIp, port);
        }

        private static bool IsVirtualAdapterDescription(string niDesc)
        {
            if (string.IsNullOrEmpty(niDesc)) return false;
            string[] tokens = new string[]
            {
                "tailscale", "virtual", "hyper-v", "vethernet", "vmware",
                "virtualbox", "vbox", "wsl", "docker", "npcap", "loopback",
                "hamachi", "zerotier", "wireguard", "radmin", "tunnel", "teredo", "isatap"
            };
            foreach (string t in tokens)
            {
                if (niDesc.Contains(t)) return true;
            }
            return false;
        }

        private static List<string> GetAllLocalIpv4Addresses()
        {
            List<string> gatewayIps = new List<string>();
            List<string> physicalIps = new List<string>();
            List<string> virtualFallbackIps = new List<string>();
            try
            {
                foreach (NetworkInterface ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback ||
                        ni.NetworkInterfaceType == NetworkInterfaceType.Tunnel)
                    {
                        continue;
                    }
                    string niDesc = ((ni.Name ?? "") + " " + (ni.Description ?? "")).ToLowerInvariant();
                    if (niDesc.Contains("tailscale")) continue;
                    bool isVirtual = IsVirtualAdapterDescription(niDesc);

                    IPInterfaceProperties ipProps = ni.GetIPProperties();
                    bool hasGateway = false;
                    foreach (GatewayIPAddressInformation gw in ipProps.GatewayAddresses)
                    {
                        if (gw.Address != null &&
                            gw.Address.AddressFamily == AddressFamily.InterNetwork &&
                            !IPAddress.IsLoopback(gw.Address) &&
                            !gw.Address.ToString().Equals("0.0.0.0", StringComparison.Ordinal))
                        {
                            hasGateway = true;
                            break;
                        }
                    }

                    foreach (UnicastIPAddressInformation ua in ipProps.UnicastAddresses)
                    {
                        if (ua.Address.AddressFamily != AddressFamily.InterNetwork || IPAddress.IsLoopback(ua.Address))
                        {
                            continue;
                        }
                        string ipStr = ua.Address.ToString();
                        if (ipStr.StartsWith("169.254.", StringComparison.Ordinal) || IsTailscaleIpv4(ipStr))
                        {
                            continue;
                        }
                        if (isVirtual)
                        {
                            if (!virtualFallbackIps.Contains(ipStr)) virtualFallbackIps.Add(ipStr);
                        }
                        else if (hasGateway)
                        {
                            if (!gatewayIps.Contains(ipStr)) gatewayIps.Add(ipStr);
                        }
                        else
                        {
                            if (!physicalIps.Contains(ipStr)) physicalIps.Add(ipStr);
                        }
                    }
                }
            }
            catch { }

            List<string> result = new List<string>();
            foreach (string ip in gatewayIps) result.Add(ip);
            foreach (string ip in physicalIps)
            {
                if (!result.Contains(ip)) result.Add(ip);
            }
            if (result.Count == 0)
            {
                foreach (string ip in virtualFallbackIps)
                {
                    if (!result.Contains(ip)) result.Add(ip);
                }
            }
            return result;
        }

        private static string FindTailscaleExePath()
        {
            string pf = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
            string pf86 = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86);
            string localApp = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            string[] candidates = new string[]
            {
                Path.Combine(pf, "Tailscale\\tailscale.exe"),
                Path.Combine(pf86, "Tailscale\\tailscale.exe"),
                Path.Combine(localApp, "Tailscale\\tailscale.exe")
            };
            foreach (string c in candidates)
            {
                if (!string.IsNullOrEmpty(c) && File.Exists(c)) return c;
            }
            return "tailscale.exe";
        }

        private static bool RunTailscaleCli(string exePath, string arguments, int timeoutMs, out int exitCode, out string stdout, out string stderr, out bool missingBinary)
        {
            exitCode = -1;
            stdout = "";
            stderr = "";
            missingBinary = false;
            try
            {
                ProcessStartInfo psi = new ProcessStartInfo();
                psi.FileName = exePath;
                psi.Arguments = arguments;
                psi.UseShellExecute = false;
                psi.RedirectStandardOutput = true;
                psi.RedirectStandardError = true;
                psi.CreateNoWindow = true;
                using (Process proc = Process.Start(psi))
                {
                    if (proc == null) return false;
                    stdout = proc.StandardOutput.ReadToEnd();
                    stderr = proc.StandardError.ReadToEnd();
                    if (!proc.WaitForExit(timeoutMs))
                    {
                        try { proc.Kill(); } catch { }
                        return false;
                    }
                    exitCode = proc.ExitCode;
                    return true;
                }
            }
            catch (System.ComponentModel.Win32Exception)
            {
                missingBinary = true;
                return false;
            }
            catch
            {
                return false;
            }
        }

        private static string ParseFirstHttpsUrl(string text)
        {
            if (string.IsNullOrEmpty(text)) return "";
            string[] tokens = text.Split(new char[] { ' ', '\t', '\r', '\n', '"', '\'' }, StringSplitOptions.RemoveEmptyEntries);
            foreach (string tok in tokens)
            {
                if (tok.StartsWith("https://", StringComparison.OrdinalIgnoreCase) || tok.StartsWith("http://", StringComparison.OrdinalIgnoreCase))
                {
                    return tok.TrimEnd('.', ',', ')');
                }
            }
            return "";
        }

        private void ShowTailscaleDownloadPrompt()
        {
            RunOnUi(delegate
            {
                Form dlg = new Form();
                dlg.Text = "Install Tailscale for Windows";
                dlg.Size = new Size(440, 230);
                dlg.FormBorderStyle = FormBorderStyle.FixedDialog;
                dlg.MaximizeBox = false;
                dlg.MinimizeBox = false;
                dlg.StartPosition = FormStartPosition.CenterParent;
                dlg.BackColor = _bg;
                dlg.ForeColor = _textPrimary;
                if (_appIcon != null) try { dlg.Icon = _appIcon; } catch { }

                Label lblTitle = new Label();
                lblTitle.Text = "Tailscale Was Not Found";
                lblTitle.Font = new Font("Segoe UI", 12.5f, FontStyle.Bold);
                lblTitle.ForeColor = _cyan;
                lblTitle.BackColor = Color.Transparent;
                lblTitle.Location = new Point(22, 18);
                lblTitle.AutoSize = true;

                Label lblMsg = new Label();
                lblMsg.Text = "Install Tailscale on this PC to enable remote 100.x.y.z streaming outside your home Wi-Fi network.";
                lblMsg.Font = new Font("Segoe UI", 9.5f);
                lblMsg.ForeColor = _textSecondary;
                lblMsg.BackColor = Color.Transparent;
                lblMsg.Location = new Point(22, 50);
                lblMsg.Size = new Size(386, 44);

                LinkLabel lnk = new LinkLabel();
                lnk.Text = "https://tailscale.com/download/windows";
                lnk.LinkColor = _sky;
                lnk.ActiveLinkColor = _green;
                lnk.BackColor = Color.Transparent;
                lnk.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
                lnk.Location = new Point(22, 98);
                lnk.AutoSize = true;
                lnk.LinkClicked += delegate
                {
                    try { Process.Start("https://tailscale.com/download/windows"); } catch { }
                };

                CyberPillButton btnDownload = CreatePillButton("Download Tailscale", _green, _bg, 168, 34, 17, _cyan);
                btnDownload.GradientStartColor = _green;
                btnDownload.GradientEndColor = _cyan;
                btnDownload.Location = new Point(22, 138);
                btnDownload.Click += delegate
                {
                    try { Process.Start("https://tailscale.com/download/windows"); } catch { }
                    dlg.Close();
                };

                CyberPillButton btnClose = CreatePillButton("Close", _surfaceAlt, _textPrimary, 96, 34, 17, _border);
                btnClose.Location = new Point(202, 138);
                btnClose.Click += delegate { dlg.Close(); };

                dlg.Controls.Add(lblTitle);
                dlg.Controls.Add(lblMsg);
                dlg.Controls.Add(lnk);
                dlg.Controls.Add(btnDownload);
                dlg.Controls.Add(btnClose);
                dlg.ShowDialog(this);
            });
        }

        private void RefreshTailscaleStatusAsync(bool interactiveLoginIfLoggedOut, bool showMissingPrompt)
        {
            if (_tailscaleChecking) return;
            _tailscaleChecking = true;

            Thread tsThread = new Thread((ThreadStart)delegate
            {
                try
                {
                    string exe = FindTailscaleExePath();
                    int code;
                    string stdout;
                    string stderr;
                    bool missing;
                    RunTailscaleCli(exe, "ip -4", 6000, out code, out stdout, out stderr, out missing);
                    if (missing)
                    {
                        lock (_syncLock)
                        {
                            _tailscaleInstalled = false;
                            _tailscaleLoggedIn = false;
                            _tailscaleIpv4 = "";
                            _tailscaleStatusMessage = "Tailscale not installed";
                        }
                        AppendLog("Tailscale CLI not found. Install Tailscale for Windows for remote access.");
                        UpdateQrAndAddressLabels();
                        RefreshSettingsUi();
                        if (showMissingPrompt) ShowTailscaleDownloadPrompt();
                        return;
                    }

                    string detectedIp = "";
                    foreach (string line in (stdout ?? "").Split(new char[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                    {
                        string cand = line.Trim();
                        if (IsTailscaleIpv4(cand))
                        {
                            detectedIp = cand;
                            break;
                        }
                    }

                    if (!string.IsNullOrEmpty(detectedIp))
                    {
                        string prevIp;
                        lock (_syncLock)
                        {
                            prevIp = _tailscaleIpv4 ?? "";
                            _tailscaleInstalled = true;
                            _tailscaleLoggedIn = true;
                            _tailscaleIpv4 = detectedIp;
                            _tailscaleStatusMessage = "Connected (" + detectedIp + ")";
                        }
                        AppendLog("Tailscale remote IP ready: " + detectedIp);
                        if (_isRunning && !string.Equals(prevIp, detectedIp, StringComparison.Ordinal))
                        {
                            RunOnUi(delegate { RestartServerCleanly(); });
                        }
                        UpdateQrAndAddressLabels();
                        RefreshSettingsUi();
                        return;
                    }

                    lock (_syncLock)
                    {
                        _tailscaleInstalled = true;
                        _tailscaleLoggedIn = false;
                        _tailscaleIpv4 = "";
                        _tailscaleStatusMessage = interactiveLoginIfLoggedOut ? "Opening Tailscale login..." : "Tailscale installed (sign in required)";
                    }
                    UpdateQrAndAddressLabels();
                    RefreshSettingsUi();

                    if (interactiveLoginIfLoggedOut)
                    {
                        AppendLog("Tailscale not logged in yet - starting `tailscale up`...");
                        bool openedBrowser = false;
                        try
                        {
                            ProcessStartInfo psiUp = new ProcessStartInfo();
                            psiUp.FileName = exe;
                            psiUp.Arguments = "up";
                            psiUp.UseShellExecute = false;
                            psiUp.RedirectStandardOutput = true;
                            psiUp.RedirectStandardError = true;
                            psiUp.CreateNoWindow = true;
                            using (Process pUp = Process.Start(psiUp))
                            {
                                if (pUp != null)
                                {
                                    DateTime deadline = DateTime.UtcNow.AddSeconds(25);
                                    while (DateTime.UtcNow < deadline && !pUp.HasExited)
                                    {
                                        string errChunk = "";
                                        try { errChunk = pUp.StandardError.ReadLine() ?? ""; } catch { }
                                        string urlFound = ParseFirstHttpsUrl(errChunk);
                                        if (!string.IsNullOrEmpty(urlFound) && !openedBrowser)
                                        {
                                            openedBrowser = true;
                                            try { Process.Start(urlFound); } catch { }
                                            lock (_syncLock) { _tailscaleStatusMessage = "Complete Tailscale login in browser"; }
                                            AppendLog("Opened Tailscale sign-in URL in browser: " + urlFound);
                                            RefreshSettingsUi();
                                        }
                                        Thread.Sleep(350);
                                    }
                                    if (!openedBrowser)
                                    {
                                        string remOut = "";
                                        string remErr = "";
                                        try { remOut = pUp.StandardOutput.ReadToEnd(); } catch { }
                                        try { remErr = pUp.StandardError.ReadToEnd(); } catch { }
                                        string fallbackUrl = ParseFirstHttpsUrl(remOut + " " + remErr);
                                        if (!string.IsNullOrEmpty(fallbackUrl))
                                        {
                                            openedBrowser = true;
                                            try { Process.Start(fallbackUrl); } catch { }
                                            AppendLog("Opened Tailscale sign-in URL in browser: " + fallbackUrl);
                                        }
                                    }
                                }
                            }
                        }
                        catch { }

                        for (int attempt = 0; attempt < 8; attempt++)
                        {
                            Thread.Sleep(1500);
                            int c2;
                            string o2;
                            string e2;
                            bool m2;
                            if (RunTailscaleCli(exe, "ip -4", 4000, out c2, out o2, out e2, out m2))
                            {
                                foreach (string ln in (o2 ?? "").Split(new char[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                                {
                                    string cand2 = ln.Trim();
                                    if (IsTailscaleIpv4(cand2))
                                    {
                                        lock (_syncLock)
                                        {
                                            _tailscaleLoggedIn = true;
                                            _tailscaleIpv4 = cand2;
                                            _tailscaleStatusMessage = "Connected (" + cand2 + ")";
                                        }
                                        AppendLog("Tailscale connected: " + cand2);
                                        if (_isRunning)
                                        {
                                            RunOnUi(delegate { RestartServerCleanly(); });
                                        }
                                        UpdateQrAndAddressLabels();
                                        RefreshSettingsUi();
                                        return;
                                    }
                                }
                            }
                        }
                    }

                    UpdateQrAndAddressLabels();
                    RefreshSettingsUi();
                }
                finally
                {
                    _tailscaleChecking = false;
                }
            });
            tsThread.IsBackground = true;
            tsThread.Start();
        }

        private static string ReadBody(HttpListenerRequest req)
        {
            using (StreamReader reader = new StreamReader(req.InputStream, req.ContentEncoding ?? Encoding.UTF8))
            {
                return reader.ReadToEnd();
            }
        }

        private Dictionary<string, object> ParseJsonObject(string json)
        {
            if (string.IsNullOrEmpty(json)) return new Dictionary<string, object>();
            try
            {
                Dictionary<string, object> obj = _json.Deserialize<Dictionary<string, object>>(json);
                return obj ?? new Dictionary<string, object>();
            }
            catch
            {
                return new Dictionary<string, object>();
            }
        }

        private void WriteJson(HttpListenerResponse res, int statusCode, object payload)
        {
            string raw = _json.Serialize(payload);
            byte[] bytes = Encoding.UTF8.GetBytes(raw);
            res.StatusCode = statusCode;
            res.ContentType = "application/json; charset=utf-8";
            res.ContentLength64 = bytes.Length;
            res.OutputStream.Write(bytes, 0, bytes.Length);
            res.OutputStream.Flush();
            res.Close();
        }

        private HostState LoadState()
        {
            try
            {
                if (File.Exists(_stateFilePath))
                {
                    string raw = File.ReadAllText(_stateFilePath, Encoding.UTF8);
                    HostState loaded = _json.Deserialize<HostState>(raw);
                    if (loaded != null) return loaded;
                }
            }
            catch { }
            return new HostState();
        }

        private void SaveState()
        {
            try
            {
                string raw = _json.Serialize(_state);
                File.WriteAllText(_stateFilePath, raw, Encoding.UTF8);
                RestrictPathToCurrentUser(_stateFilePath, false);
            }
            catch { }
        }

        private static void RestrictPathToCurrentUser(string path, bool isDirectory)
        {
            try
            {
                WindowsIdentity current = WindowsIdentity.GetCurrent();
                if (current == null || current.User == null) return;
                if (isDirectory && Directory.Exists(path))
                {
                    DirectoryInfo di = new DirectoryInfo(path);
                    DirectorySecurity ds = di.GetAccessControl();
                    ds.SetAccessRuleProtection(true, false);
                    ds.AddAccessRule(new FileSystemAccessRule(
                        current.User,
                        FileSystemRights.FullControl,
                        InheritanceFlags.ContainerInherit | InheritanceFlags.ObjectInherit,
                        PropagationFlags.None,
                        AccessControlType.Allow
                    ));
                    di.SetAccessControl(ds);
                }
                else if (!isDirectory && File.Exists(path))
                {
                    FileInfo fi = new FileInfo(path);
                    FileSecurity fs = fi.GetAccessControl();
                    fs.SetAccessRuleProtection(true, false);
                    fs.AddAccessRule(new FileSystemAccessRule(
                        current.User,
                        FileSystemRights.FullControl,
                        AccessControlType.Allow
                    ));
                    fi.SetAccessControl(fs);
                }
            }
            catch { }
        }

        private void AppendLog(string message)
        {
            string line = string.Format("[{0:HH:mm:ss}] {1}", DateTime.Now, message);
            lock (_syncLock)
            {
                _activityLog.Add(line);
                if (_activityLog.Count > 120) _activityLog.RemoveAt(0);
            }
            RunOnUi(delegate
            {
                if (_txtLog != null && !_txtLog.IsDisposed)
                {
                    _txtLog.AppendText(line + Environment.NewLine);
                }
            });
        }

        [STAThread]
        public static void Main(string[] args)
        {
            ServicePointManager.DefaultConnectionLimit = 24;
            ServicePointManager.Expect100Continue = false;
            ServicePointManager.SecurityProtocol |= (SecurityProtocolType)3072;
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            if (!SelfInstaller.HandleInstallerArgsOrPrompt(args))
            {
                return;
            }
            Application.Run(new MainForm());
        }
    }

    internal static class QrEncoder
    {
        private sealed class QrSpec
        {
            public readonly int Size;
            public readonly int DataCw;
            public readonly int EccPerBlock;
            public readonly int G1Blocks;
            public readonly int G1Data;
            public readonly int G2Blocks;
            public readonly int G2Data;
            public readonly int[] Align;

            public QrSpec(int size, int dataCw, int eccPerBlock, int g1Blocks, int g1Data, int g2Blocks, int g2Data, int[] align)
            {
                Size = size;
                DataCw = dataCw;
                EccPerBlock = eccPerBlock;
                G1Blocks = g1Blocks;
                G1Data = g1Data;
                G2Blocks = g2Blocks;
                G2Data = g2Data;
                Align = align;
            }
        }

        private static readonly QrSpec[] SpecsM = new QrSpec[]
        {
            null,
            new QrSpec(21, 16, 10, 1, 16, 0, 0, new int[0]),
            new QrSpec(25, 28, 16, 1, 28, 0, 0, new int[] { 6, 18 }),
            new QrSpec(29, 44, 26, 1, 44, 0, 0, new int[] { 6, 22 }),
            new QrSpec(33, 64, 18, 2, 32, 0, 0, new int[] { 6, 26 }),
            new QrSpec(37, 86, 24, 2, 43, 0, 0, new int[] { 6, 30 }),
            new QrSpec(41, 108, 16, 4, 27, 0, 0, new int[] { 6, 34 }),
            new QrSpec(45, 124, 18, 4, 31, 0, 0, new int[] { 6, 22, 38 }),
            new QrSpec(49, 154, 22, 2, 38, 2, 39, new int[] { 6, 24, 42 }),
            new QrSpec(53, 182, 22, 3, 36, 2, 37, new int[] { 6, 26, 46 })
        };

        private static readonly byte[] GfExp = new byte[512];
        private static readonly byte[] GfLog = new byte[256];

        static QrEncoder()
        {
            int x = 1;
            for (int i = 0; i < 255; i++)
            {
                GfExp[i] = (byte)x;
                GfLog[x] = (byte)i;
                x <<= 1;
                if ((x & 0x100) != 0) x ^= 0x11d;
            }
            for (int i = 255; i < 512; i++)
            {
                GfExp[i] = GfExp[i - 255];
            }
        }

        private static byte GfMul(byte a, byte b)
        {
            if (a == 0 || b == 0) return 0;
            return GfExp[GfLog[a] + GfLog[b]];
        }

        private static byte[] RsGenerator(int deg)
        {
            byte[] poly = new byte[] { 1 };
            for (int i = 0; i < deg; i++)
            {
                byte[] next = new byte[poly.Length + 1];
                byte factor = GfExp[i];
                for (int j = 0; j < poly.Length; j++)
                {
                    next[j] ^= poly[j];
                    next[j + 1] ^= GfMul(poly[j], factor);
                }
                poly = next;
            }
            return poly;
        }

        private static byte[] RsRemainder(byte[] data, int eccLen)
        {
            byte[] gen = RsGenerator(eccLen);
            byte[] res = new byte[data.Length + eccLen];
            Array.Copy(data, 0, res, 0, data.Length);
            for (int i = 0; i < data.Length; i++)
            {
                byte coef = res[i];
                if (coef != 0)
                {
                    for (int j = 0; j < gen.Length; j++)
                    {
                        res[i + j] ^= GfMul(gen[j], coef);
                    }
                }
            }
            byte[] ecc = new byte[eccLen];
            Array.Copy(res, data.Length, ecc, 0, eccLen);
            return ecc;
        }

        private static void PushBits(List<int> bits, int val, int len)
        {
            for (int i = len - 1; i >= 0; i--)
            {
                bits.Add((val >> i) & 1);
            }
        }

        public static bool[,] BuildMatrix(string text)
        {
            byte[] raw = Encoding.UTF8.GetBytes(text ?? "");
            int ver = 1;
            while (ver < SpecsM.Length && raw.Length + 2 > SpecsM[ver].DataCw)
            {
                ver++;
            }
            if (ver >= SpecsM.Length) ver = SpecsM.Length - 1;
            QrSpec spec = SpecsM[ver];
            int payloadLen = Math.Min(raw.Length, spec.DataCw - 2);

            List<int> bits = new List<int>();
            PushBits(bits, 0x4, 4); // Byte mode indicator
            PushBits(bits, payloadLen, 8);
            for (int i = 0; i < payloadLen; i++)
            {
                PushBits(bits, raw[i], 8);
            }
            int capBits = spec.DataCw * 8;
            PushBits(bits, 0, Math.Min(4, capBits - bits.Count));
            while (bits.Count % 8 != 0) bits.Add(0);

            List<byte> dataCw = new List<byte>();
            for (int i = 0; i < bits.Count; i += 8)
            {
                int v = 0;
                for (int j = 0; j < 8; j++)
                {
                    v = (v << 1) | bits[i + j];
                }
                dataCw.Add((byte)v);
            }
            byte[] pads = new byte[] { 0xec, 0x11 };
            int pi = 0;
            while (dataCw.Count < spec.DataCw)
            {
                dataCw.Add(pads[pi % 2]);
                pi++;
            }

            List<byte[]> blocks = new List<byte[]>();
            List<byte[]> eccBlocks = new List<byte[]>();
            int offset = 0;
            for (int b = 0; b < spec.G1Blocks; b++)
            {
                byte[] slice = new byte[spec.G1Data];
                dataCw.CopyTo(offset, slice, 0, spec.G1Data);
                offset += spec.G1Data;
                blocks.Add(slice);
                eccBlocks.Add(RsRemainder(slice, spec.EccPerBlock));
            }
            for (int b = 0; b < spec.G2Blocks; b++)
            {
                byte[] slice = new byte[spec.G2Data];
                dataCw.CopyTo(offset, slice, 0, spec.G2Data);
                offset += spec.G2Data;
                blocks.Add(slice);
                eccBlocks.Add(RsRemainder(slice, spec.EccPerBlock));
            }

            List<byte> interleaved = new List<byte>();
            int maxDataLen = Math.Max(spec.G1Data, spec.G2Data);
            for (int i = 0; i < maxDataLen; i++)
            {
                for (int b = 0; b < blocks.Count; b++)
                {
                    if (i < blocks[b].Length) interleaved.Add(blocks[b][i]);
                }
            }
            for (int i = 0; i < spec.EccPerBlock; i++)
            {
                for (int b = 0; b < eccBlocks.Count; b++)
                {
                    if (i < eccBlocks[b].Length) interleaved.Add(eccBlocks[b][i]);
                }
            }

            int n = spec.Size;
            bool[,] mod = new bool[n, n];
            bool[,] isFunc = new bool[n, n];

            Action<int, int, bool> setFn = delegate(int r, int c, bool val)
            {
                if (r >= 0 && r < n && c >= 0 && c < n)
                {
                    mod[r, c] = val;
                    isFunc[r, c] = true;
                }
            };

            Action<int, int> drawFinder = delegate(int top, int left)
            {
                for (int dr = -1; dr <= 7; dr++)
                {
                    for (int dc = -1; dc <= 7; dc++)
                    {
                        int r = top + dr;
                        int c = left + dc;
                        if (r < 0 || r >= n || c < 0 || c >= n) continue;
                        bool on = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6 &&
                                  (dr == 0 || dr == 6 || dc == 0 || dc == 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
                        setFn(r, c, on);
                    }
                }
            };

            drawFinder(0, 0);
            drawFinder(0, n - 7);
            drawFinder(n - 7, 0);

            for (int i = 8; i < n - 8; i++)
            {
                setFn(6, i, i % 2 == 0);
                setFn(i, 6, i % 2 == 0);
            }

            for (int ri = 0; ri < spec.Align.Length; ri++)
            {
                int r0 = spec.Align[ri];
                for (int ci = 0; ci < spec.Align.Length; ci++)
                {
                    int c0 = spec.Align[ci];
                    if (isFunc[r0, c0]) continue;
                    for (int dr = -2; dr <= 2; dr++)
                    {
                        for (int dc = -2; dc <= 2; dc++)
                        {
                            setFn(r0 + dr, c0 + dc, Math.Max(Math.Abs(dr), Math.Abs(dc)) != 1);
                        }
                    }
                }
            }

            for (int i = 0; i < 9; i++)
            {
                if (i != 6)
                {
                    isFunc[8, i] = true;
                    isFunc[i, 8] = true;
                }
            }
            for (int i = 0; i < 8; i++)
            {
                isFunc[8, n - 1 - i] = true;
                isFunc[n - 1 - i, 8] = true;
            }
            setFn(n - 8, 8, true);

            if (ver >= 7)
            {
                int rem = ver;
                for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >> 11) * 0x1f25);
                int verBits = (ver << 12) | rem;
                for (int i = 0; i < 18; i++)
                {
                    bool bit = ((verBits >> i) & 1) == 1;
                    int a = i / 3;
                    int b = (n - 11) + (i % 3);
                    setFn(a, b, bit);
                    setFn(b, a, bit);
                }
            }

            List<bool> codeBits = new List<bool>(interleaved.Count * 8);
            for (int i = 0; i < interleaved.Count; i++)
            {
                byte cw = interleaved[i];
                for (int b = 7; b >= 0; b--)
                {
                    codeBits.Add(((cw >> b) & 1) == 1);
                }
            }

            int bitIdx = 0;
            for (int right = n - 1; right >= 1; right -= 2)
            {
                if (right == 6) right = 5;
                for (int vert = 0; vert < n; vert++)
                {
                    for (int j = 0; j < 2; j++)
                    {
                        int c = right - j;
                        bool upward = ((right + 1) & 2) == 0;
                        int r = upward ? n - 1 - vert : vert;
                        if (!isFunc[r, c] && bitIdx < codeBits.Count)
                        {
                            mod[r, c] = codeBits[bitIdx++];
                        }
                    }
                }
            }

            bool[,] best = ApplyMaskAndFormat(mod, isFunc, n, 0);
            int bestPen = ScorePenalty(best, n);
            for (int mid = 1; mid < 8; mid++)
            {
                bool[,] cand = ApplyMaskAndFormat(mod, isFunc, n, mid);
                int pen = ScorePenalty(cand, n);
                if (pen < bestPen)
                {
                    bestPen = pen;
                    best = cand;
                }
            }
            return best;
        }

        private static bool MaskMatch(int maskId, int r, int c)
        {
            switch (maskId)
            {
                case 0: return (r + c) % 2 == 0;
                case 1: return r % 2 == 0;
                case 2: return c % 3 == 0;
                case 3: return (r + c) % 3 == 0;
                case 4: return ((r / 2) + (c / 3)) % 2 == 0;
                case 5: return ((r * c) % 2) + ((r * c) % 3) == 0;
                case 6: return (((r * c) % 2) + ((r * c) % 3)) % 2 == 0;
                default: return (((r + c) % 2) + ((r * c) % 3)) % 2 == 0;
            }
        }

        private static bool[,] ApplyMaskAndFormat(bool[,] mod, bool[,] isFunc, int n, int maskId)
        {
            bool[,] m = new bool[n, n];
            for (int r = 0; r < n; r++)
            {
                for (int c = 0; c < n; c++)
                {
                    bool v = mod[r, c];
                    if (!isFunc[r, c] && MaskMatch(maskId, r, c)) v = !v;
                    m[r, c] = v;
                }
            }

            int data5 = maskId; // ECC Level M (00) << 3 | maskId
            int rem = data5;
            for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >> 9) * 0x537);
            int fmt = ((data5 << 10) | rem) ^ 0x5412;

            for (int i = 0; i < 6; i++) m[8, i] = ((fmt >> (14 - i)) & 1) == 1;
            m[8, 7] = ((fmt >> 8) & 1) == 1;
            m[8, 8] = ((fmt >> 7) & 1) == 1;
            m[7, 8] = ((fmt >> 6) & 1) == 1;
            for (int i = 0; i < 6; i++) m[i, 8] = ((fmt >> i) & 1) == 1;
            for (int i = 0; i < 8; i++) m[8, n - 1 - i] = ((fmt >> i) & 1) == 1;
            for (int i = 8; i < 15; i++) m[n - 15 + i, 8] = ((fmt >> i) & 1) == 1;
            return m;
        }

        private static int ScorePenalty(bool[,] m, int n)
        {
            int pen = 0;
            for (int r = 0; r < n; r++)
            {
                int run = 1;
                for (int c = 1; c < n; c++)
                {
                    if (m[r, c] == m[r, c - 1]) run++;
                    else { if (run >= 5) pen += run - 2; run = 1; }
                }
                if (run >= 5) pen += run - 2;
            }
            for (int c = 0; c < n; c++)
            {
                int run = 1;
                for (int r = 1; r < n; r++)
                {
                    if (m[r, c] == m[r - 1, c]) run++;
                    else { if (run >= 5) pen += run - 2; run = 1; }
                }
                if (run >= 5) pen += run - 2;
            }
            for (int r = 0; r < n - 1; r++)
            {
                for (int c = 0; c < n - 1; c++)
                {
                    if (m[r, c] == m[r, c + 1] && m[r, c] == m[r + 1, c] && m[r, c] == m[r + 1, c + 1]) pen += 3;
                }
            }
            return pen;
        }

        public static Bitmap RenderBitmap(string text, int scale)
        {
            if (scale < 1) scale = 4;
            bool[,] matrix = BuildMatrix(text);
            int n = matrix.GetLength(0);
            int quiet = 2;
            int total = (n + quiet * 2) * scale;
            Bitmap bmp = new Bitmap(total, total);
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.Clear(Color.White);
                using (SolidBrush dark = new SolidBrush(Color.FromArgb(11, 15, 25)))
                {
                    for (int r = 0; r < n; r++)
                    {
                        for (int c = 0; c < n; c++)
                        {
                            if (matrix[r, c])
                            {
                                g.FillRectangle(dark, (c + quiet) * scale, (r + quiet) * scale, scale, scale);
                            }
                        }
                    }
                }
            }
            return bmp;
        }
    }
}
