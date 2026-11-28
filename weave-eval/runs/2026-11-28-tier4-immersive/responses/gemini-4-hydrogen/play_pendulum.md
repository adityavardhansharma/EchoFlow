Here is a live pendulum physics simulation—slide the string length to see how longer strings swing slower and increase the oscillation period.

```weave
@weave 1 id: play_pendulum title: "Pendulum simulation"
$len = 1.5
$theta = 0.7
$omega = 0
$running = true
root = Card(gap: m, enter: fade) [
  Title("Simple pendulum", subtitle: "T = 2π√(L/g)", icon: "pendulum"),
  Canvas(view: [0, 0, 100, 100], h: l, label: "Swinging pendulum of length {$len} m", onTap: p => [!set($theta, 0.75), !set($omega, 0), !haptic(click)]) [
    line(25, 10, 75, 10, stroke: outline, width: 2),
    line(50, 10, bobX, bobY, stroke: primary, width: 2),
    circle(50, 10, 2.5, fill: outline),
    circle(bobX, bobY, 6, fill: primary)
  ],
  Slider($len, min: 0.3, max: 3.0, step: 0.1, label: "Length (L)", suffix: " m", format: dec(1)),
  Stat [
    Metric("Period (T)", period, format: dec(2), suffix: " s", tone: primary),
    Metric("Angle", $theta * 57.2958, format: dec(0), suffix: "°", tone: secondary)
  ],
  Row(gap: s) [
    Button($running ? "Pause" : "Play", icon: $running ? "pause" : "play_arrow", w: 1/2, onTap: [!toggle($running), !haptic(click)]),
    Button("Release", variant: tonal, icon: "refresh", w: 1/2, onTap: [!set($theta, 0.75), !set($omega, 0), !haptic(click)])
  ]
]
visLen = 20 + $len * 22
bobX = 50 + visLen * sin($theta)
bobY = 10 + visLen * cos($theta)
period = 2 * 3.14159 * sqrt($len / 9.81)
on frame -> !if($running, [
  !set($omega, $omega - (9.81 / $len) * sin($theta) * dt),
  !set($theta, $theta + $omega * dt)
], [])
```
