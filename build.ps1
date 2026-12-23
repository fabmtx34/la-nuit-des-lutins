param([string]$PaperHome="$PSScriptRoot/.build/paper",[string]$JdkBin="")
$ErrorActionPreference="Stop"
Set-Location $PSScriptRoot
function Tool($name){
    if($JdkBin){return (Join-Path $JdkBin $name)}
    return (Get-Command $name -CommandType Application).Source
}
New-Item -Type Directory -Force .build,dist,$PaperHome | Out-Null
if (!(Test-Path "$PaperHome/libraries/io/papermc/paper/paper-api")) {
    $sha="ef3dbc68b013deafdbbee3bebf1ba351671ebcda94a8f136809b7532d5ba2fe1"
    $url="https://fill-data.papermc.io/v1/objects/$sha/paper-26.2-135.jar"
    Invoke-WebRequest $url -OutFile "$PaperHome/paper.jar" -UserAgent "Lutins/1.0 (Paper plugin build)"
    if((Get-FileHash "$PaperHome/paper.jar").Hash -ne $sha){throw "Empreinte Paper incorrecte"}
    Push-Location $PaperHome
    try {
        & (Tool java) "-Dpaperclip.patchonly=true" -jar paper.jar
        if($LASTEXITCODE){throw "Préparation de Paper"}
    } finally {Pop-Location}
}
$cp=(Get-ChildItem "$PaperHome/libraries" -Recurse -Filter *.jar).FullName -join [IO.Path]::PathSeparator
$out=".build/classes-"+[guid]::NewGuid()
& (Tool javac) -encoding UTF-8 -proc:none -cp $cp -d $out src/Lutins.java src/WaveClock.java src/Progression.java src/Horde.java src/WaveBudget.java src/RoleStats.java src/PlayerStats.java src/VillageFiche.java src/VillageEntrainement.java src/VillageRepas.java src/Stats.java src/Banc.java src/Rapport.java src/DecoTable.java src/DecoPose.java src/DecoJeu.java src/Village.java src/VillageAffaires.java src/VillageCoffre.java src/VillageHorloge.java src/VillageAbri.java src/VillageSol.java src/VillageEquipement.java src/VillageLumieres.java src/VillageCarnet.java src/VillageDecor.java src/CombatRules.java src/CombatThreat.java src/Combat.java
if($LASTEXITCODE){throw "Compilation du plugin"}
& (Tool jar) --create --no-manifest --date=2026-06-20T00:00:00Z --file dist/lutins.zip assets pack.mcmeta
if($LASTEXITCODE){throw "Pack de ressources"}
& (Tool jar) --create --date=2026-06-20T00:00:00Z --file dist/Lutins-Paper-1.6.6.jar -C $out . -C resources . -C dist lutins.zip
if($LASTEXITCODE){throw "Archive du plugin"}
Get-FileHash dist/*
