$url = "https://api.adoptium.net/v3/binary/latest/25/ga/windows/x64/jre/hotspot/normal/eclipse"

$filename = "OpenJDK.zip";

Write-Host "Downloading $filename (approx. 50MB)"

[Net.ServicePointManager]::SecurityProtocol = "tls12, tls11, tls"
Invoke-WebRequest -Uri $url -OutFile $filename

Write-Host "Extracting $filename to $PSScriptRoot"

# The archive contains a single top-level folder (jdk-25...-jre): extract to a
# temporary folder and move that folder to "jre"
$tmp = Join-Path $PSScriptRoot "jre_tmp"
Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
Expand-Archive -Path $filename -DestinationPath $tmp -Force
$inner = Get-ChildItem -Path $tmp -Directory | Select-Object -First 1
Move-Item -Path $inner.FullName -Destination (Join-Path $PSScriptRoot "jre")
Remove-Item -Recurse -Force $tmp
