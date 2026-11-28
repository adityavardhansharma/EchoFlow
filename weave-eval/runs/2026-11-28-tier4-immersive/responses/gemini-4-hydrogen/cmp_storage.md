Here is a breakdown of the three cloud storage plans by effective price per GB per month.

```weave
@weave 1 id: cmp_storage title: "Cloud storage value"
plans = [
  {Plan: "100 GB", GB: 100, Price_mo: 130, Per_GB: round(130 / 100, 2)},
  {Plan: "200 GB", GB: 200, Price_mo: 210, Per_GB: round(210 / 200, 2)},
  {Plan: "2 TB (2000 GB)", GB: 2000, Price_mo: 650, Per_GB: round(650 / 2000, 2)}
]
root = Card(gap: m, enter: fade) [
  Title("Cloud storage: ₹ per GB/month", icon: "cloud_queue"),
  Stat [
    Metric("100 GB", 130 / 100, format: dec(2), prefix: "₹", suffix: "/GB", tone: warning),
    Metric("200 GB", 210 / 200, format: dec(2), prefix: "₹", suffix: "/GB", tone: secondary),
    Metric("2 TB", 650 / 2000, format: dec(2), prefix: "₹", suffix: "/GB", tone: success)
  ],
  BarChart(plans, x: "Plan", y: "Per_GB", h: s),
  Table(plans, sort: true),
  Callout("At ₹{650 / 2000 | dec(2)}/GB, the 2 TB plan is 4× cheaper per GB than the 100 GB plan.", kind: info)
]
```
