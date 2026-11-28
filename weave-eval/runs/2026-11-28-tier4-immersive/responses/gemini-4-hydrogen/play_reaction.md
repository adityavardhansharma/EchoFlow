Test your reflexes: tap the pad to start, wait until it turns green, then tap as fast as you can.

```weave
@weave 1 id: play_reaction title: "Reaction time"
$phase = "idle"
$wait = 0
$elapsed = 0
$lastMs = 0
$bestMs = 0
$seed = 1
root = Card(gap: m, enter: fade) [
  Title("Reaction time test", icon: "timer"),
  Surface(
    tone: boxTone,
    emphasis: high,
    shape: l,
    h: l,
    pad: xl,
    onTap: !if($phase == "idle" or $phase == "result" or $phase == "early", [
      !inc($seed),
      !set($wait, 1.5 + rand($seed + 1, 1) * 2.5),
      !set($elapsed, 0),
      !set($phase, "waiting"),
      !haptic(click)
    ], !if($phase == "waiting", [
      !set($phase, "early"),
      !haptic(reject)
    ], [
      !set($lastMs, round($elapsed * 1000, 0)),
      !if($bestMs == 0 or round($elapsed * 1000, 0) < $bestMs, !set($bestMs, round($elapsed * 1000, 0)), []),
      !set($phase, "result"),
      !haptic(confirm)
    ]))
  ) [
    Column(align: center, gap: xs) [
      Icon(boxIcon, size: xl),
      Text(headline, style: headlineSmall, align: center),
      Text(subtext, style: bodyMedium, align: center)
    ]
  ],
  Stat [
    Metric("Last", $lastMs, format: int, suffix: " ms", tone: primary),
    Metric("Best", $bestMs, format: int, suffix: " ms", tone: success)
  ]
]
boxTone = $phase == "waiting" ? warning : ($phase == "go" ? success : ($phase == "early" ? error : primary))
boxIcon = $phase == "go" ? "touch_app" : ($phase == "early" ? "warning" : ($phase == "waiting" ? "hourglass_top" : "bolt"))
headline = $phase == "idle" ? "Tap to start" : ($phase == "waiting" ? "Wait for green..." : ($phase == "go" ? "TAP NOW!" : ($phase == "early" ? "Too soon!" : "{$lastMs} ms")))
subtext = $phase == "result" or $phase == "early" ? "Tap anywhere to try again" : ($phase == "waiting" ? "Hold steady" : "Measure your reflex speed")
on frame -> !if($phase == "waiting", [
  !if($wait - dt <= 0, [!set($phase, "go"), !set($elapsed, 0), !haptic(heavy)], !set($wait, $wait - dt))
], !if($phase == "go", !set($elapsed, $elapsed + dt), []))
```
