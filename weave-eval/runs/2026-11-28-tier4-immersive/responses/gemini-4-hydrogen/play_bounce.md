Here is an interactive bouncing ball simulation—adjust the gravity slider or pick a planet preset, and tap anywhere on the canvas to drop the ball.

```weave
@weave 1 id: play_bounce title: "Bouncing ball"
$y = 15
$v = 0
$gravity = 160
$bounces = 0
root = Card(gap: m, enter: fade) [
  Title("Bouncing ball", subtitle: "Gravity: {$gravity | int} units/s²", icon: "sports_basketball"),
  Canvas(view: [0, 0, 100, 100], h: l, label: "Bouncing ball, tap to drop", onTap: p => [!set($y, min(85, max(10, p.y))), !set($v, 0), !set($bounces, 0), !haptic(click)]) [
    rect(0, 95, 100, 5, fill: surfaceVariant),
    circle(50, $y, 5, fill: primary)
  ],
  Slider($gravity, min: 25, max: 400, step: 5, label: "Gravity", format: int),
  Flow(gap: xs) [
    Chip("Moon (27)", selected: $gravity == 27, onTap: !set($gravity, 27)),
    Chip("Mars (60)", selected: $gravity == 60, onTap: !set($gravity, 60)),
    Chip("Earth (160)", selected: $gravity == 160, onTap: !set($gravity, 160)),
    Chip("Jupiter (380)", selected: $gravity == 380, onTap: !set($gravity, 380))
  ],
  Row(justify: between, align: center) [
    Stat [
      Metric("Height", max(0, 90 - $y), format: dec(0), tone: primary),
      Metric("Bounces", $bounces, format: int, tone: secondary)
    ],
    Button("Drop", icon: "arrow_downward", onTap: [!set($y, 12), !set($v, 0), !set($bounces, 0), !haptic(click)])
  ]
]
on frame -> [
  !if($y >= 90 and $v > 2, [!set($v, -$v * 0.8), !inc($bounces), !haptic(tick)], !set($v, $y >= 90 and $v > 0 ? 0 : $v + $gravity * dt)),
  !set($y, min(90, $y + $v * dt))
]
```
