Compare monthly price per GB using 1 TB = 1,000 GB.
```weave
@weave 1 id: storage title: "Cloud storage"
root = Card(gap: m) [Table([{plan: "100 GB", gb: 100, price: 130, unit: 130 / 100}, {plan: "200 GB", gb: 200, price: 210, unit: 210 / 200}, {plan: "2 TB", gb: 2000, price: 650, unit: 650 / 2000}], cols: [col("Plan", "plan"), col("Monthly price", "price"), col("₹/GB/month", "unit")], sort: true)]
```
