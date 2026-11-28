Pick any multiplication table from 1 to 12 with the slider, then switch between studying the full table and testing yourself.

```weave
@weave 1 id: learn_tables title: "Multiplication tables"
$table = 7
$mode = "Study"
$step = 1
$revealed = false
root = Card(gap: m, enter: fade) [
  Title("Table of {$table}", icon: "calculate"),
  Slider($table, min: 1, max: 12, step: 1, label: "Choose table", format: int),
  Segmented($mode, options: ["Study", "Practice"]),
  when($mode == "Study", studyView),
  when($mode == "Practice", practiceView)
]
studyView = Column(gap: xs) [
  Grid(cols: 2, gap: xs) [
    each(range(12), i => Surface(tone: primary, emphasis: low, pad: s, shape: s) [
      Text("**{$table} × {i + 1}** = {$table * (i + 1)}", align: center)
    ])
  ]
]
practiceView = Column(gap: m) [
  Surface(tone: secondary, emphasis: low, pad: l, shape: m) [
    Column(gap: s, align: center) [
      Text("Question {$step} of 12", style: labelMedium, tone: muted),
      Text("{$table} × {$step} = ?", style: headlineMedium),
      when($revealed, Text("**{$table * $step}**", style: headlineSmall, tone: success))
    ]
  ],
  Row(gap: s, justify: center) [
    Button($revealed ? "Hide" : "Reveal answer", variant: tonal, icon: "visibility", onTap: [!toggle($revealed), !haptic(click)]),
    Button("Next", variant: filled, icon: "arrow_forward", onTap: [!set($step, $step >= 12 ? 1 : $step + 1), !set($revealed, false), !haptic(tick)])
  ]
]
on change($table) -> [!set($revealed, false), !haptic(tick)]
```
