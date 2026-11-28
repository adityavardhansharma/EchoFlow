Here is a tip splitter starting at ₹2,400 with a 10% tip split 4 ways—adjust the bill, tip percentage, or group size below.

```weave
@weave 1 id: tip_calc title: "Tip splitter"
$bill = 2400
$tipPct = 10
$people = 4
root = Card(gap: m, enter: fade) [
  Title("Tip splitter", subtitle: "{$bill | inr} + {$tipPct}% tip ÷ {$people} people", icon: "restaurant"),
  Slider($bill, min: 200, max: 20000, step: 100, label: "Bill amount", format: inr),
  Segmented($tipPct, options: [0, 5, 10, 15, 20], suffix: "%"),
  Stepper($people, min: 1, max: 20, step: 1, label: "Split between", suffix: " people"),
  Stat [
    Metric("Each pays", perPerson, format: inr, tone: primary, size: l),
    Metric("Total bill", total, format: inr, tone: secondary),
    Metric("Tip", tipAmt, format: inr, tone: tertiary)
  ]
]
tipAmt = $bill * $tipPct / 100
total = $bill + tipAmt
perPerson = total / $people
on change($people) -> !haptic(tick)
on change($tipPct) -> !haptic(tick)
```
