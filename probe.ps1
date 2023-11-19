param([ValidateSet('evidence','target')][string]$Capture='evidence')
$ErrorActionPreference='Stop'
$run=[guid]::NewGuid().ToString('N')
$env:JAVA_TOOL_OPTIONS="-Dinvest.probe=true -Dinvest.testId=$run"
$id=[guid]::NewGuid().ToString()
foreach($round in 1,2){
 $start=Get-Date
 $log="evidence\$run-$round.log"
 $psi=New-Object System.Diagnostics.ProcessStartInfo
 $psi.FileName=$env:ComSpec
 $psi.Arguments="/d /c run.bat > $log 2>&1"
 $psi.WorkingDirectory=$pwd.Path
 $psi.UseShellExecute=$false
 $psi.CreateNoWindow=$true
 $proc=[Diagnostics.Process]::Start($psi)
 $signal=$null
 try {
  for($i=0;$i -lt 180;$i++){
   if($proc.HasExited){Get-Content $log -Tail 20; throw 'Launcher exited'}
   $signal=Get-ChildItem .runtime -Filter "probe-$run-*" | Where-Object {$_.LastWriteTime -gt $start -and $_.Name -match '^probe-[a-f0-9]+-\d+$' -and $_.Length} | Select-Object -First 1
   if($signal){break}
   Start-Sleep -Milliseconds 500
  }
  if(!$signal){throw 'Startup timeout'}
  $url="http://127.0.0.1:$(Get-Content $signal.FullName)"
  function Trade($v,$day,$op,$qty,$price,$lot=0){
   Invoke-RestMethod "$url/api/events" -Method Post -ContentType application/json -Headers @{'X-Lab'='local'} -Body (@{version=$v;day=$day;side=$op;ticker='SUN';shares=$qty;cents=$price;fx=10000;lot=$lot}|ConvertTo-Json)|Out-Null
  }
  if($round -eq 1){
   Trade 0 2024-01-01 BUY 25 10000
   Trade 1 2024-02-01 BUY 20 11000
   Trade 2 2024-03-01 SPLIT 2 0
   Trade 3 2024-04-01 SELL 10 6000 2
   Trade 4 2024-05-01 DIVIDEND 0 50
   try{Trade 4 2024-06-01 BUY 1 1000;throw 'stale version accepted'}catch{if([int]$_.Exception.Response.StatusCode -ne 409){throw}}
   try{Trade 5 2024-06-01 SELL 1000 1000;throw 'oversell'}catch{if([int]$_.Exception.Response.StatusCode -ne 400){throw}}
  }
  $d=Invoke-RestMethod "$url/api/state"
  if($d.version -ne 5 -or $d.dividends -ne 4000 -or $d.realized -ne 5000 -or $d.nav -ne 1074000 -or $d.lots.Count -ne 2){throw 'unexpected book'}
  if((Invoke-RestMethod "$url/openapi.json").openapi -ne '3.1.0'){throw 'schema'}
  Write-Output "Round $round version 5, NAV 1074000, realized 5000"
  if($round -eq 2){
   foreach($mode in 'light','dark'){
    $edge='C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
    $argsList="--headless --disable-gpu --disable-background-networking --no-first-run --user-data-dir=""$pwd\.runtime\$run-$mode"" --window-size=1400,950 --virtual-time-budget=3000 --screenshot=""$pwd\$Capture\$mode.png"" $url/#$mode"
    $browser=Start-Process -FilePath $edge -WindowStyle Hidden -ArgumentList $argsList -PassThru
    if(!$browser.WaitForExit(30000) -or !(Test-Path "$Capture/$mode.png")){throw 'Capture failed'}
   }
  }
 } finally {
  if($signal){New-Item -ItemType File ($signal.FullName+'.stop') | Out-Null}
  if(!$proc.WaitForExit(30000)){throw 'Shutdown timeout'}
  Write-Output "Launcher exit $($proc.ExitCode) in $(((Get-Date)-$start).TotalSeconds)s $log"
  if($proc.ExitCode -ne 0){throw 'Launcher failed'}
 }
}
