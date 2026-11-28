Tap Start, wait for the colour to change, then tap the panel as quickly as you can. Don’t tap early!

```weave
@weave 1 id: reaction_test title: "Reaction time"
$phase = 0
$elapsed = 0
$result = 0
root = Column(gap: m, align: center) [
  Surface(tone: $phase == 2 ? success : ($phase == 3 ? error : primary), emphasis: high, h: xl, onTap: !if($phase == 2, [!set($result, $elapsed), !set($phase, 3), !haptic(confirm)], !if($phase == 1, [!set($phase, 4), !haptic(reject)], !set($phase, $phase)))) [Text($phase == 0 ? "Ready?" : ($phase == 1 ? "Wait…" : ($phase == 2 ? "TAP!" : ($phase == 3 ? "Nice!" : "Too soon!"))), style: headlineLarge, align: center)],
  Button("Start / try again", onTap: [!set($elapsed, 0), !set($phase, 1)]),
  Metric("Your time", $result, suffix: " ms", tone: primary)
]
on every(0.01s) when $phase == 2 -> !inc($elapsed, by: 10)
on appear -> !set($phase, 0)
on every(1s) when $phase == 1 -> !if(rand($elapsed, $elapsed + 1) > 0.7, !set($phase, 2), !set($phase, 1))
```
