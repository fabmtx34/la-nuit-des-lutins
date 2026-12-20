# Alphabet original, chaque chiffre octal décrit une rangée de trois pixels.
Add-Type -AssemblyName System.Drawing
$rows=[ordered]@{
 D='65556'; G='34753'; H='55755'; ':'='01010'
 A='25755'; C='34443'; E='74647'; I='72227'; L='44447'; N='57775'; O='75557'; P='65644'
 R='65655'; S='34216'; T='72222'; U='55557'; V='55552'; Q='75573'; '+'='02720'
 '0'='75557'; '1'='26227'; '2'='71647'; '3'='71217'; '4'='55711'; '5'='74617'
 '6'='34757'; '7'='71122'; '8'='75757'; '9'='75716'
 B='65656'; '/'='11244'; F='74644'; M='57555'
}
$base="$PSScriptRoot/assets/noel"
$chars=$rows.Keys -join ''
$bmp=[Drawing.Bitmap]::new((3*$chars.Length),248)
for($i=0;$i -lt $chars.Length;$i++){
    $mask=$rows[[string]$chars[$i]]
    for($y=0;$y -lt 5;$y++){
        for($x=0;$x -lt 3;$x++){
            if(([int]$mask.Substring($y,1) -band (4 -shr $x)) -ne 0){
                $bmp.SetPixel((3*$i+$x),$y,[Drawing.Color]::White)
            }
        }
    }
}
$bmp.Save("$base/textures/font/mini.png",[Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()
# Une ligne de la barre d’action est centrée en x, à hauteur écran - 72.
$space=[ordered]@{' '=4}
foreach($i in -16,-8,-4,-2,-1,1,2,4,8,16){$space[[string][char](0xe100+$i)]=$i}
@{providers=@(@{type='space';advances=$space})} | ConvertTo-Json -Depth 6 | Set-Content "$base/font/shift.json"
for($up=46;$up -le 246;$up+=10){
    $provider=[ordered]@{type='bitmap';file='noel:font/mini.png';height=248;ascent=$up;chars=@($chars)}
    @{providers=@($provider;@{type='space';advances=@{' '=4}})} | ConvertTo-Json -Depth 6 | Set-Content "$base/font/h$up.json"
}
