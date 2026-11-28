Here is a tip splitter starting with a ₹2,400 bill, 10% tip, and 4 people.

```weave
@weave 1 id: tip_calc title: "Tip Splitter"
$bill = 2400
$tipPct = 10
$people = 4
root = Card(gap: m) [
  Title("Tip Splitter", subtitle: "Split bill and tip evenly", icon: "payments"),
  Slider($bill, min: 200, max: 20000, step: 100, label: "Bill amount", format: inr),
  Segmented($tipPct, options: [0, 5, 10, 15, 20], suffix: "%"),
  Stepper($people, min: 1, max: 20, step: 1, label: "Number of people"),
  Stat [
    Metric("Per person", perPerson, format: inr, tone: primary),
    Metric("Tip ({$tipPct}%)", tipAmount, format: inr, tone: secondary),
    Metric("Total bill", totalBill, format: inr, tone: neutral)
  ]
]
tipAmount = $bill * $tipPct / 100
totalBill = $bill + tipAmount
perPerson = totalBill / $people
on change($tipPct) -> !haptic(tick)
on change($people) -> !haptic(tick)
```
