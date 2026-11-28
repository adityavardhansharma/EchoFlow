Pack for five days by ticking items off as they go into your bag.

```weave
@weave 1 id: beach_pack title: "Beach trip packing"
$items = [false, false, false, false, false, false, false, false, false, false, false, false]
root = Column(gap: m) [
  Text("Clothing & beach"),
  Check($items[0], label: "5 outfits and comfortable evening clothes"), Check($items[1], label: "Swimwear and cover-up"), Check($items[2], label: "Sunscreen, sunglasses and sun hat"), Check($items[3], label: "Sandals and walking shoes"),
  Text("Essentials"),
  Check($items[4], label: "Toiletries and any medicines"), Check($items[5], label: "Phone, charger and power bank"), Check($items[6], label: "Travel documents and wallet"), Check($items[7], label: "Reusable water bottle"),
  Text("Useful extras"),
  Check($items[8], label: "Beach towel"), Check($items[9], label: "Light rain layer"), Check($items[10], label: "Book or headphones"), Check($items[11], label: "Laundry bag"),
  Text("Remember to check the forecast and your accommodation’s towel policy.")
]
```
