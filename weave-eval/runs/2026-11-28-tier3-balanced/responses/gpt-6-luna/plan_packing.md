Tick items off as you pack for five days by the beach.

```weave
@weave 1 id: beach_packing title: "Beach trip packing"
root = Column(gap: m) [
  Section(title: "Clothes", open: true) [Check($a, label: "5 outfits and underwear"), Check($b, label: "Swimwear (2 sets)"), Check($c, label: "Light cover-up"), Check($d, label: "Sleepwear"), Check($e, label: "Sandals and walking shoes")],
  Section(title: "Sun and beach", open: true) [Check($f, label: "Sunscreen"), Check($g, label: "Hat and sunglasses"), Check($h, label: "Beach towel"), Check($i, label: "Reusable water bottle"), Check($j, label: "Beach bag")],
  Section(title: "Essentials", open: true) [Check($k, label: "Toiletries and medication"), Check($l, label: "Phone, charger and travel documents"), Check($m, label: "Book or other entertainment")]
]
$a = false
$b = false
$c = false
$d = false
$e = false
$f = false
$g = false
$h = false
$i = false
$j = false
$k = false
$l = false
$m = false
```
