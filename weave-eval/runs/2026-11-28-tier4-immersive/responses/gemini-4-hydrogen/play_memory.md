Here is an 8-pair memory card game—tap cards to flip them and match all 8 pairs in as few moves as possible.

```weave
@weave 1 id: play_memory title: "Memory match (8 pairs)" size: full
js fn makeDeck(seed) = """
  const symbols = ["🍎","🚀","🌟","🎵","🐙","🔥","🍀","💎"];
  const deck = [...symbols, ...symbols];
  let s = seed * 9301 + 49297;
  for (let i = deck.length - 1; i > 0; i--) {
    s = (s * 9301 + 49297) % 233280;
    const j = s % (i + 1);
    [deck[i], deck[j]] = [deck[j], deck[i]];
  }
  return deck;
"""
$seed = 1
$deck = makeDeck(1)
$open = []
$matched = []
$moves = 0
$wait = 0
root = Card(gap: m, enter: fade) [
  Title("Memory match", subtitle: "{len($matched) / 2 | int} / 8 pairs · {$moves} moves", icon: "grid_view"),
  Progress(len($matched) / 16, tone: success),
  Grid(cols: 4, gap: xs) [
    tile(0), tile(1), tile(2), tile(3),
    tile(4), tile(5), tile(6), tile(7),
    tile(8), tile(9), tile(10), tile(11),
    tile(12), tile(13), tile(14), tile(15)
  ],
  when(len($matched) == 16, Callout("All 8 pairs matched in {$moves} moves!", kind: success)),
  Button("Shuffle new game", variant: outlined, icon: "refresh", onTap: [
    !inc($seed),
    !set($deck, makeDeck($seed + 1)),
    !set($open, []),
    !set($matched, []),
    !set($moves, 0),
    !set($wait, 0),
    !haptic(click)
  ])
]
fn tile(i) = Surface(
  tone: i in $matched ? success : (i in $open ? primary : neutral),
  emphasis: i in $matched or i in $open ? medium : low,
  pad: m,
  shape: m,
  onTap: !if($wait == 0 and not (i in $matched) and not (i in $open), [
    !if(len($open) == 0, [!set($open, [i]), !haptic(tick)], [
      !inc($moves),
      !if($deck[$open[0]] == $deck[i], [
        !push($matched, $open[0]),
        !push($matched, i),
        !set($open, []),
        !haptic(confirm),
        !if(len($matched) + 2 == 16, !confetti, [])
      ], [
        !push($open, i),
        !set($wait, 0.8),
        !haptic(reject)
      ])
    ])
  ], [])
) [
  Text(i in $matched or i in $open ? $deck[i] : "?", style: titleLarge, align: center)
]
on every(200ms) when $wait > 0 -> !if($wait <= 0.2, [!set($wait, 0), !set($open, [])], !set($wait, $wait - 0.2))
```
