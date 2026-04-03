$serverRoot = "C:\WalhallaMMO-TestServer"
Set-Location $serverRoot
python -m http.server 8123 --bind 0.0.0.0
