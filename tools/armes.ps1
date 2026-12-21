$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
Add-Type -AssemblyName System.Drawing
function Draw-Line($g,$rgb,$width,$x1,$y1,$x2,$y2){
  $pen=[Drawing.Pen]::new([Drawing.ColorTranslator]::FromHtml("#$rgb"),$width)
  $g.DrawLine($pen,$x1,$y1,$x2,$y2);$pen.Dispose()
}
function Paint-Polygon($g,$rgb,[int[]]$xy){
  $points=for($i=0;$i -lt $xy.Count;$i+=2){[Drawing.Point]::new($xy[$i],$xy[$i+1])}
  $brush=[Drawing.SolidBrush]::new([Drawing.ColorTranslator]::FromHtml("#$rgb"))
  $g.FillPolygon($brush,[Drawing.Point[]]$points);$brush.Dispose()
}
function Fill-Rect($g,$rgb,$x,$y,$w,$h){
  $brush=[Drawing.SolidBrush]::new([Drawing.ColorTranslator]::FromHtml("#$rgb"))
  $g.FillRectangle($brush,$x,$y,$w,$h);$brush.Dispose()
}
function Handle($g,$accent){
  Draw-Line $g '282230' 7 4 28 24 8
  Draw-Line $g '614236' 5 4 28 24 8
  Draw-Line $g 'aa7650' 2 4 27 23 8
  Draw-Line $g $accent 3 2 27 5 30
}
function Weapon-Model($id,$size,$base='minecraft:item/handheld'){
  @{parent=$base;textures=@{layer0="noel:item/$id"};display=@{
    thirdperson_righthand=@{rotation=@(0,-90,55);translation=@(0,3.8,.5);scale=@($size,$size,$size)}
    thirdperson_lefthand=@{rotation=@(0,90,-55);translation=@(0,3.8,.5);scale=@($size,$size,$size)}
  }} | ConvertTo-Json -Depth 10 | Set-Content "assets/noel/models/item/$id.json"
}
$ids='candy_cane','serrated_sword','christmas_hammer','ice_staff','demolition_mace','chief_axe','santa_sceptre','ice_shard','frost_ball','dark_magic'
foreach($id in $ids){
 $im=[Drawing.Bitmap]::new(32,32,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
 $g=[Drawing.Graphics]::FromImage($im)
 $g.SmoothingMode=[Drawing.Drawing2D.SmoothingMode]::None
 switch($id){
  candy_cane {
    Draw-Line $g '721728' 8 5 27 23 9
    Draw-Line $g 'fff3d9' 6 5 27 23 9
    Draw-Line $g 'fff3d9' 6 23 9 23 5
    Draw-Line $g 'fff3d9' 6 23 5 19 5
    Draw-Line $g 'fff3d9' 5 19 5 16 8
    for($i=0;$i -lt 4;$i++){Draw-Line $g 'c83243' 3 (5+4*$i) (25-4*$i) (10+4*$i) (27-4*$i)}
    Draw-Line $g 'ce324a' 3 21 5 23 8
  }
  serrated_sword {
    Handle $g 'e2b64b'
    Paint-Polygon $g '333735' @(8,20,19,7,30,1,29,12,25,11,25,16,21,15,21,20,17,19,13,24)
    Paint-Polygon $g '94a69f' @(10,20,21,8,28,4,27,10,23,9,23,14,19,13,19,18,15,17,12,22)
    Draw-Line $g 'eaf3dc' 2 13 19 27 5
    Draw-Line $g '1e724c' 5 6 17 15 26
    Draw-Line $g 'e7be54' 2 7 17 15 25
  }
  christmas_hammer {
    Handle $g 'e2c36d'
    Paint-Polygon $g '302540' @(11,4,22,1,31,10,28,21,17,24,7,14)
    Paint-Polygon $g '6f4894' @(12,6,21,3,28,10,26,19,17,21,10,13)
    Paint-Polygon $g 'c1a8da' @(12,6,21,3,27,9,17,13)
    Paint-Polygon $g '4b3366' @(17,13,27,9,26,19,17,21)
    Draw-Line $g 'eec55f' 3 10 11 18 20
    Draw-Line $g 'eec55f' 3 20 5 28 13
    Fill-Rect $g 'f9e3a8' 17 12 3 3
  }
  ice_staff {
    Handle $g '83ddf6'
    Draw-Line $g '6b94aa' 4 5 27 23 9
    Draw-Line $g 'ccecff' 2 5 26 23 8
    Paint-Polygon $g '286987' @(17,10,18,3,25,1,30,7,27,16,21,19)
    Paint-Polygon $g '71cced' @(19,10,20,4,25,3,28,7,26,14,22,16)
    Paint-Polygon $g 'e1fbff' @(20,4,25,3,23,11,21,13)
    Paint-Polygon $g '3d9fc6' @(25,3,28,7,26,14,23,11)
  }
  demolition_mace {
    Handle $g 'd28a3c'
    Paint-Polygon $g '303138' @(17,3,26,1,31,8,29,16,22,20,13,13)
    Paint-Polygon $g '777b7d' @(18,5,25,3,28,8,27,14,22,17,16,12)
    Draw-Line $g 'b7beae' 2 18 6 25 4
    Draw-Line $g 'bb5e23' 4 15 12 23 19
    foreach($xy in @(17,6),@(25,5),@(26,12),@(20,14)){Fill-Rect $g 'd8c897' $xy[0] $xy[1] 3 3}
  }
  chief_axe {
    Handle $g 'deb754'
    Paint-Polygon $g '302334' @(10,3,18,4,23,1,30,3,31,12,26,18,20,15,15,20,7,17,4,9)
    Paint-Polygon $g 'c1bac6' @(7,8,11,5,17,7,20,12,14,17,8,15)
    Paint-Polygon $g 'c1bac6' @(23,3,28,5,29,10,25,15,20,12)
    Draw-Line $g 'f6eadc' 2 7 8 9 14
    Draw-Line $g 'f6eadc' 2 28 5 29 10
    Draw-Line $g 'e9b64f' 4 17 8 23 14
  }
  santa_sceptre {
    Handle $g 'e0b84c'
    Draw-Line $g '852a33' 5 4 27 23 8
    for($i=0;$i -lt 4;$i++){Draw-Line $g 'f5c55c' 2 (6+4*$i) (25-4*$i) (9+4*$i) (27-4*$i)}
    Paint-Polygon $g '5d1425' @(15,4,21,5,23,0,26,5,30,3,31,11,26,17,20,16,15,11)
    Paint-Polygon $g 'efbc4e' @(17,6,21,7,23,3,26,7,29,5,29,10,25,14,21,14,17,10)
    Fill-Rect $g 'b83142' 22 8 5 5
    Fill-Rect $g 'ff7675' 22 8 2 2
  }
  ice_shard {
    Paint-Polygon $g '376a87' @(3,18,15,1,28,9,29,14,17,31,8,27)
    Paint-Polygon $g '77d1ef' @(6,18,15,4,25,10,26,14,17,28,10,25)
    Paint-Polygon $g 'e5fbff' @(15,4,19,9,10,23,6,18)
    Paint-Polygon $g '459cce' @(19,9,25,10,26,14,17,28,14,22)
  }
  frost_ball {
    Paint-Polygon $g '508bad' @(9,3,22,3,29,10,29,22,22,29,10,29,3,22,3,11)
    Paint-Polygon $g 'b2e3fa' @(10,5,21,5,27,11,27,21,21,27,11,27,5,21,5,11)
    Paint-Polygon $g 'edfbff' @(10,6,20,6,21,12,11,16,6,12)
    Paint-Polygon $g '80c0e0' @(14,22,24,14,26,21,20,26,11,26)
    Draw-Line $g 'f2fdff' 2 11 9 16 9
  }
  dark_magic {
    Paint-Polygon $g '451326' @(11,3,21,3,29,11,29,21,21,29,11,29,3,21,3,11)
    Paint-Polygon $g 'a52c4e' @(12,5,20,5,27,12,27,20,20,27,12,27,5,20,5,12)
    Paint-Polygon $g 'f1b34f' @(16,6,20,13,26,16,20,20,16,26,12,20,6,16,12,12)
    Fill-Rect $g 'ffe7a0' 14 14 4 4
  }
 }
 $g.Dispose();$im.Save("$PWD/assets/noel/textures/item/$id.png",[Drawing.Imaging.ImageFormat]::Png);$im.Dispose()
 $size=switch($id){candy_cane{.76}serrated_sword{.9}christmas_hammer{1.25}ice_staff{1.0}demolition_mace{1.1}chief_axe{1.23}santa_sceptre{1.05}default{.65}}
 Weapon-Model $id $size
}
# A genuine cubical gift with a wrapping ribbon and two raised bow loops.
$im=[Drawing.Bitmap]::new(16,16,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
$g=[Drawing.Graphics]::FromImage($im)
Fill-Rect $g '981e39' 0 0 16 16
Fill-Rect $g 'd43845' 1 1 14 14
Fill-Rect $g 'f15e56' 1 1 14 1
Fill-Rect $g 'ffdc76' 6 0 4 16
Fill-Rect $g 'ffdc76' 0 6 16 4
Fill-Rect $g 'b9852d' 9 0 1 16
Fill-Rect $g 'b9852d' 0 9 16 1
$g.Dispose();$im.Save("$PWD/assets/noel/textures/item/christmas_gift.png",[Drawing.Imaging.ImageFormat]::Png);$im.Dispose()
function Cube($from,$to){
 $faces=@{};foreach($side in 'north','south','east','west','up','down'){$faces[$side]=@{texture='#gift';uv=@(0,0,16,16)}}
 @{from=$from;to=$to;faces=$faces}
}
@{textures=@{gift='noel:item/christmas_gift';particle='noel:item/christmas_gift'};elements=@(
    (Cube @(2,2,2) @(14,14,14));(Cube @(3,14,6) @(7,16,10));(Cube @(9,14,6) @(13,16,10))
  );display=@{
    thirdperson_righthand=@{rotation=@(0,45,0);translation=@(0,2,0);scale=@(.62,.62,.62)}
    thirdperson_lefthand=@{rotation=@(0,-45,0);translation=@(0,2,0);scale=@(.62,.62,.62)}
    ground=@{rotation=@(0,0,0);translation=@(0,3,0);scale=@(.55,.55,.55)}
  }} | ConvertTo-Json -Depth 12 | Set-Content assets/noel/models/item/christmas_gift.json
