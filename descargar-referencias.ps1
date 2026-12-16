$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force references | Out-Null
$repos = @('vladislav805/RFM-Radio','iusmac/RevampedFMRadio','LineageOS/android_packages_apps_FMRadio','pantgr/dvb-fm-android','android/nowinandroid','android/compose-samples')
foreach ($repo in $repos) {
 $name = $repo.Split('/')[1]; $dest = Join-Path references "$name.zip"
 try { Invoke-WebRequest "https://api.github.com/repos/$repo/zipball" -OutFile $dest; Get-FileHash $dest -Algorithm SHA256 | Out-File "$dest.sha256" } catch { Write-Warning "No descargado: $repo : $_" }
}
