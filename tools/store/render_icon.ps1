param([string]$Out, [int]$Size = 512)
# Renders the adaptive launcher icon (ic_launcher_background + ic_launcher_foreground) as a
# full-bleed square PNG for Google Play (Play applies its own rounded mask). Geometry mirrors
# app/src/main/res/drawable/ic_launcher_*.xml in the 108x108 viewport.
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = 'Stop'
$s = $Size / 108.0

function P([double]$x, [double]$y) { New-Object System.Drawing.PointF ([float]($x * $s)), ([float]($y * $s)) }
function C([string]$hex) {
    if ($hex.Length -eq 9) { # #AARRGGBB
        $a = [Convert]::ToInt32($hex.Substring(1, 2), 16)
        $c = [System.Drawing.ColorTranslator]::FromHtml('#' + $hex.Substring(3))
        return [System.Drawing.Color]::FromArgb($a, $c)
    }
    [System.Drawing.ColorTranslator]::FromHtml($hex)
}
function Blend($stops) {
    $b = New-Object System.Drawing.Drawing2D.ColorBlend $stops.Count
    $b.Positions = [float[]]($stops | ForEach-Object { $_[0] })
    $b.Colors = [System.Drawing.Color[]]($stops | ForEach-Object { C $_[1] })
    $b
}
function Linear($x1, $y1, $x2, $y2, $stops) {
    $b = New-Object System.Drawing.Drawing2D.LinearGradientBrush (P $x1 $y1), (P $x2 $y2), (C '#000000'), (C '#FFFFFF')
    $b.InterpolationColors = Blend $stops
    $b.WrapMode = [System.Drawing.Drawing2D.WrapMode]::TileFlipXY
    $b
}
function CirclePath($cx, $cy, $r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.AddEllipse([float](($cx - $r) * $s), [float](($cy - $r) * $s), [float](2 * $r * $s), [float](2 * $r * $s))
    $p
}
# Radial gradient: GDI+ PathGradientBrush blends are listed from the edge inward, so reverse.
function Radial($cx, $cy, $r, $stops) {
    $path = CirclePath $cx $cy $r
    $b = New-Object System.Drawing.Drawing2D.PathGradientBrush $path
    $rev = @($stops | ForEach-Object { , @((1.0 - $_[0]), $_[1]) }); [array]::Reverse($rev)
    $b.InterpolationColors = Blend $rev
    @($b, $path)
}

$bmp = New-Object System.Drawing.Bitmap $Size, $Size, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
$g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality

# Background (full bleed): radial #2B3A55 -> #0B0E16, center (54,40), radius 80.
$g.Clear((C '#0B0E16'))
$bg = Radial 54 40 80 @(@(0.0, '#2B3A55'), @(1.0, '#0B0E16'))
$g.FillPath($bg[0], $bg[1])

# Glow behind the bolt.
$glow = Radial 56 70 22 @(@(0.0, '#4DFFC94A'), @(0.45, '#1FFFC94A'), @(1.0, '#00FFC94A'))
$g.FillPath($glow[0], $glow[1])

# Bolt.
$bolt = New-Object System.Drawing.Drawing2D.GraphicsPath
$bolt.AddPolygon([System.Drawing.PointF[]]@((P 58 49), (P 46 69), (P 55 69), (P 49 85), (P 66 63), (P 57 63), (P 63 49)))
$g.FillPath((Linear 50 49 62 85 @(@(0.0, '#FFF3A0'), @(0.45, '#FFC94A'), @(1.0, '#FF8C1A'))), $bolt)

# Cloud: union of three circles and a base rectangle with one shared gradient.
$cloud = New-Object System.Drawing.Drawing2D.GraphicsPath ([System.Drawing.Drawing2D.FillMode]::Winding)
foreach ($c in @(@(42, 45, 10), @(56, 37, 14), @(68, 45, 10))) {
    $cloud.AddEllipse([float](($c[0] - $c[2]) * $s), [float](($c[1] - $c[2]) * $s), [float](2 * $c[2] * $s), [float](2 * $c[2] * $s))
}
$cloud.AddRectangle((New-Object System.Drawing.RectangleF ([float](42 * $s)), ([float](43 * $s)), ([float](26 * $s)), ([float](12 * $s))))
$g.FillPath((Linear 54 23 54 55 @(@(0.0, '#FFFFFF'), @(0.55, '#E9EDF2'), @(1.0, '#B8C2CE'))), $cloud)

# Rain drops (teardrops, tip up).
foreach ($d in @(@(36, 62), @(42, 73), @(72, 62), @(67, 74))) {
    $x = $d[0]; $y = $d[1]; $k = 1.3255
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.AddBezier((P $x $y), (P ($x + 0.6) ($y + 1.6)), (P ($x + 2.4) ($y + 3.4)), (P ($x + 2.4) ($y + 5.2)))
    $p.AddBezier((P ($x + 2.4) ($y + 5.2)), (P ($x + 2.4) ($y + 5.2 + $k)), (P ($x + $k) ($y + 7.6)), (P $x ($y + 7.6)))
    $p.AddBezier((P $x ($y + 7.6)), (P ($x - $k) ($y + 7.6)), (P ($x - 2.4) ($y + 5.2 + $k)), (P ($x - 2.4) ($y + 5.2)))
    $p.AddBezier((P ($x - 2.4) ($y + 5.2)), (P ($x - 2.4) ($y + 3.4)), (P ($x - 0.6) ($y + 1.6)), (P $x $y))
    $p.CloseFigure()
    $g.FillPath((Linear $x $y $x ($y + 8) @(@(0.0, '#D6F0FF'), @(1.0, '#4FA3E8'))), $p)
}

$g.Dispose()
$bmp.Save($Out, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()
"OK $Out"
