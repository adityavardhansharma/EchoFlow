Here is an interactive packing checklist for a 5-day beach trip—filter by category and tap items to tick them off as they go into your bag.

```weave
@weave 1 id: plan_packing title: "5-day beach packing"
$cat = "All"
$packed = []
items = [
  {name: "5 breathable T-shirts & 2 shorts", cat: "Clothes"},
  {name: "2 swimsuits & quick-dry cover-up", cat: "Clothes"},
  {name: "1 light evening outfit & hoodie", cat: "Clothes"},
  {name: "Flip-flops & walking sandals", cat: "Clothes"},
  {name: "SPF 50+ reef-safe sunscreen & lip balm", cat: "Beach"},
  {name: "Polarised sunglasses & sun hat", cat: "Beach"},
  {name: "Microfibre beach towel & dry bag", cat: "Beach"},
  {name: "Aloe vera gel & mosquito repellent", cat: "Toiletries"},
  {name: "Toothbrush, mini toiletries & first-aid", cat: "Toiletries"},
  {name: "Phone charger, power bank & waterproof pouch", cat: "Tech & Docs"},
  {name: "ID, booking confirmations & emergency cash", cat: "Tech & Docs"}
]
root = Card(gap: m, enter: fade) [
  Title("5-day beach trip checklist", subtitle: "{len($packed)} of {len(items)} packed", icon: "beach_access"),
  Progress(len($packed) / len(items), label: "Packing progress", showValue: true, tone: len($packed) == len(items) ? success : primary),
  Chips($cat, options: ["All", "Clothes", "Beach", "Toiletries", "Tech & Docs"], scroll: true),
  List(shown, divider: true, render: it => Item(
    it.name,
    overline: it.cat,
    lead: Icon(it.name in $packed ? "check_box" : "check_box_outline_blank", tone: it.name in $packed ? success : muted),
    onTap: [!if(it.name in $packed, !set($packed, filter($packed, p => p != it.name)), !push($packed, it.name)), !haptic(tick)]
  )),
  Row(gap: s) [
    Button("Clear all", variant: outlined, icon: "refresh", onTap: [!set($packed, []), !haptic(click)])
  ]
]
shown = $cat == "All" ? items : filter(items, it => it.cat == $cat)
```
