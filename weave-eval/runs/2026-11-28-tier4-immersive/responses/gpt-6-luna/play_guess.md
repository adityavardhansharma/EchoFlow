I’ve picked a number from 1 to 100. Make a guess and use the hint to narrow it down!

```weave
@weave 1 id: number_guess title: "Guess the number"
$secret = 42
$guess = 50
$tries = 0
root = Column(gap: m) [
  Text("Guess my number from 1 to 100."),
  Stepper($guess, min: 1, max: 100, label: "Your guess"),
  Button("Check guess", onTap: [!inc($tries), !haptic($guess == $secret ? confirm : tick)]),
  Text($guess == $secret ? "You got it in {$tries} guesses! 🎉" : ($guess < $secret ? "Higher ↑" : "Lower ↓"), style: headlineSmall, tone: primary),
  Button("New round", onTap: [!set($secret, floor(rand($tries, $tries + 1) * 100) + 1), !set($guess, 50), !set($tries, 0)], variant: outlined)
]
```
