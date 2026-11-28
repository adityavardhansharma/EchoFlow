Here’s the view.

```weave
@weave 1 id: cmp_storage title: "Storage cost"
root = Card(gap: m) [Title("Storage cost"), Table(rows, cols: [col("Plan", "plan"), col("₹/GB/month", "price" / "gb")])]
rows = [{plan: "100 GB", gb: 100, price: 130}, {plan: "200 GB", gb: 200, price: 210}, {plan: "2 TB (2000 GB)", gb: 2000, price: 650}]
```