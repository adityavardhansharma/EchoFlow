Compare the monthly price per GB (treating 2 TB as 2,000 GB).

```weave
@weave 1 id: storage_compare title: "Cloud storage plans"
root = Table([
  {plan: "100 GB", capacity: 100, price: 130, perGb: 130 / 100},
  {plan: "200 GB", capacity: 200, price: 210, perGb: 210 / 200},
  {plan: "2 TB", capacity: 2000, price: 650, perGb: 650 / 2000}
], columns: [col("Plan", "plan"), col("Price/month", "price"), col("₹/GB/month", "perGb")], sort: true)
```
