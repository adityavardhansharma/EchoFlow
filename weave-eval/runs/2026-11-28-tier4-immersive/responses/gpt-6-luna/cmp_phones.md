Compare listed prices and battery capacities.
```weave
@weave 1 id: phones title: "Phone comparison"
root = Column(gap: m) [
  Table([{phone: "Pixel 9", price: 79999, battery: 4700}, {phone: "Galaxy S25", price: 80999, battery: 3900}, {phone: "iPhone 16", price: 79900, battery: 3561}], cols: [col("Phone", "phone"), col("Price", "price"), col("Battery (mAh)", "battery")], sort: true),
  BarChart([{phone: "Pixel 9", battery: 4700}, {phone: "Galaxy S25", battery: 3900}, {phone: "iPhone 16", battery: 3561}], x: "phone", y: "battery", h: m)
]
```
