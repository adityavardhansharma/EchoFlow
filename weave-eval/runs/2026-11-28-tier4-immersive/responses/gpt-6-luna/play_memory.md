Match all eight pairs. Tap a card to reveal it, then find its partner.

```weave
@weave 1 id: memory_pairs title: "Memory match"
$cards = ["🌙", "🌻", "🐳", "🍓", "🌙", "🌻", "🐳", "🍓", "🚀", "🎸", "🚀", "🎸", "🍀", "⚽", "🍀", "⚽"]
$revealed = []
$matched = []
$moves = 0
root = Column(gap: m) [
  Stat [Metric("Moves", $moves), Metric("Pairs", len($matched) / 2, suffix: " / 8", tone: success)],
  Grid(cols: 4, gap: s) [Button($i in $matched or $i in $revealed ? $cards[$i] : "？", onTap: [!push($revealed, $i), !if(len($revealed) == 1, !inc($moves))], size: l) for $i in range(0, 16)],
  Button("Restart", onTap: [!set($revealed, []), !set($matched, []), !set($moves, 0)], variant: outlined)
]
on change($revealed) -> !if(len($revealed) >= 2, !if($cards[first($revealed)] == $cards[last($revealed)], !set($matched, $matched + $revealed), !set($revealed, [])))
```
