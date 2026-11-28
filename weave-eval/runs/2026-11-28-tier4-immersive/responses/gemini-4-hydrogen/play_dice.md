Tap the dice below to roll two 6-sided dice and see their combined total.

```weave
@weave 1 id: play_dice title: "Two-dice roller"
$dice = [3, 4]
$rolls = 0
root = Card(gap: m, enter: fade) [
  Title("Two-dice roller", subtitle: "Tap the dice to roll", icon: "casino"),
  Dice($dice, count: 2, sides: 6, onRoll: [!inc($rolls), !haptic(click)]),
  Stat [
    Metric("Total", total, format: int, tone: primary, size: l),
    Metric("Rolls", $rolls, format: int, tone: secondary)
  ],
  when(isDoubles, Callout("Doubles! Both dice landed on {$dice[0]}.", kind: success))
]
total = sum($dice)
isDoubles = len($dice) == 2 and $dice[0] == $dice[1]
```
