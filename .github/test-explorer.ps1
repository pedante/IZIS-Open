# Disposable hosted Windows runner only. Target the exact file in the verified ZIP.
param([Parameter(Mandatory)][string]$Archive)
$ErrorActionPreference = 'Stop'
if ($env:RUNNER_ENVIRONMENT -ne 'github-hosted') { throw 'Requires an isolated hosted runner' }
if (![Environment]::UserInteractive) {
    Write-Host '::notice::No interactive Windows session. Explorer double-click remains unverified.'
    exit 0
}

$folder = Join-Path $env:RUNNER_TEMP 'IZIS Explorer test'
Expand-Archive -LiteralPath $Archive -DestinationPath $folder
$file = Join-Path $folder 'INSTALL-WINDOWS.bat'
# A hosted runner can start without the Explorer shell. Start the shell before opening the folder.
if (!(Get-Process explorer -ErrorAction SilentlyContinue)) {
    Start-Process explorer.exe
    Start-Sleep 5
}
$shell = New-Object -ComObject Shell.Application
$shell.Open($folder)
for ($i=0; $i -lt 12; $i++) {
    Start-Sleep 1
    $window = $shell.Windows() | Where-Object { $_.Document.Folder.Self.Path -eq $folder } | Select-Object -First 1
    if ($window) { break }
}
if (!$window) {
    Write-Host "Explorer windows $($shell.Windows().Count) in session $((Get-Process -Id $PID).SessionId)"
    Write-Host '::notice::Explorer did not expose the requested folder. No mouse input sent.'
    exit 0
}
$entry = $window.Document.Folder.ParseName('INSTALL-WINDOWS.bat')
$window.Document.SelectItem($entry, 29)
Start-Sleep 1
if ($window.Document.SelectedItems().Item(0).Path -ne $file) { throw 'Incorrect Explorer selection' }

Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes, WindowsBase
Add-Type @'
using System.Runtime.InteropServices;
public static class ExplorerMouse {
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(System.IntPtr hwnd);
    [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
    [DllImport("user32.dll")] public static extern void mouse_event(uint flags, uint x, uint y, uint data, System.UIntPtr extra);
    [DllImport("user32.dll")] public static extern System.IntPtr GetForegroundWindow();
}
'@
[void][ExplorerMouse]::SetForegroundWindow([IntPtr]$window.HWND)
Start-Sleep -Milliseconds 500
$root = [Windows.Automation.AutomationElement]::FromHandle([IntPtr]$window.HWND)
$name = $window.Document.SelectedItems().Item(0).Name
$condition = [Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::NameProperty, $name)
$item = $root.FindFirst([Windows.Automation.TreeScope]::Descendants, $condition)
# Explorer's details view can expose a child cell under the pointer.
$rect = $item.Current.BoundingRectangle
$point = [Windows.Point]::new($rect.Left + 42, $rect.Top + ($rect.Height / 2))
if (![ExplorerMouse]::SetCursorPos($point.X, $point.Y)) { throw 'No mouse access' }
$hit = [Windows.Automation.AutomationElement]::FromPoint($point)
while ($hit -and ![Windows.Automation.Automation]::Compare($hit, $item)) {
    $hit = [Windows.Automation.TreeWalker]::RawViewWalker.GetParent($hit)
}
if (!$hit) { throw 'Pointer outside the BAT item' }
if ([ExplorerMouse]::GetForegroundWindow().ToInt64() -ne $window.HWND) { throw 'Explorer lost focus' }
if ($window.Document.SelectedItems().Item(0).Path -ne $file) { throw 'Selection changed' }
foreach ($flag in 2,4,2,4) { [ExplorerMouse]::mouse_event($flag,0,0,0,[UIntPtr]::Zero) }
Start-Sleep 5
$cmd = Get-CimInstance Win32_Process -Filter "Name='cmd.exe'" | Where-Object { $_.CommandLine -like "*$file*" }
if (!$cmd -or !(Get-CimInstance Win32_Process -Filter "ParentProcessId=$($cmd.ProcessId) AND Name='py.exe'" |
    Where-Object CommandLine -Match 'guided\.py')) {
    throw 'Double-click did not start the Python launcher'
}
Write-Host 'Explorer double-click opened the extracted Windows installer.'
