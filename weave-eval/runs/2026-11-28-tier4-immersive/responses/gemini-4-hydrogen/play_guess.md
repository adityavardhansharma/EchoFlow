I've picked a secret number from 1 to 100—make a guess below and follow the higher/lower hints to find it.

```weave
@weave 1 id: play_guess title: "Guess the number"
$seed = 7
$guess = 50
$tries = 0
$hint = "Pick a number between 1 and 100 and tap Guess."
$won = false
$history = []
root = Card(gap: m, enter: fade) [
  Title("Guess the number (1–100)", subtitle: "Attempts: {$tries}", icon: "psychology"),
  Callout($hint, kind: $won ? success : info),
  Slider($guess, min: 1, max: 100, step: 1, label: "Your guess", format: int),
  Row(gap: s, align: center) [
    Stepper($guess, min: 1, max: 100, step: 1, w: 1/2),
    Button("Guess {$guess}", variant: filled, w: 1/2, disabled: $won, onTap: [
      !inc($tries),
      !push($history, $guess),
      !if($guess == target, [
        !set($won, true),
        !set($hint, "Spot on! Secret number was {target} ({$tries + 1} tries)."),
        !confetti,
        !haptic(confirm)
      ], !if($guess < target, [
        !set($hint, "{$guess} is too low — go higher!"),
        !haptic(tick)
      ], [
        !set($hint, "{$guess} is too high — go lower!"),
        !haptic(tick)
      ]))
    ])
  ],
  when(len($history) > 0, Text("Guessed: {join($history, \", \")}", style: bodySmall, tone: muted)),
  Button("New game", variant: outlined, icon: "refresh", onTap: [
    !inc($seed),
    !set($tries, 0),
    !set($won, false),
    !set($history, []),
    !set($hint, "New number picked! Start guessing."),
    !haptic(click)
  ])
]
target = floor(rand($seed, 1) * 100) + 1
```
