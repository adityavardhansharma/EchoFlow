Here is a balanced 7-day vegetarian meal plan with breakfast, lunch, and dinner—tap any day to view the menu.

```weave
@weave 1 id: plan_meals title: "Weekly vegetarian meal plan"
$day = 0
week = [
  {b: "Poha with peanuts & lemon + masala chai", l: "Rajma chawal, cucumber raita & kachumber", d: "Palak paneer, 2 phulkas & jeera rice"},
  {b: "Moong dal chilla with mint chutney", l: "Chole, whole-wheat kulcha & onion salad", d: "Veg pulao with boondi raita & papad"},
  {b: "Oats upma with mixed veggies & curd", l: "Dal tadka, bhindi masala & 2 rotis", d: "Paneer tikka wrap with pickled onions"},
  {b: "Idli (3) with sambar & coconut chutney", l: "Kadhi pakora, steamed rice & aloo jeera", d: "Mixed veg khichdi with ghee & roasted papad"},
  {b: "Besan toast & fresh seasonal fruit", l: "Chana masala, brown rice & green salad", d: "Vegetable stir-fry with tofu & millet noodles"},
  {b: "Aloo paratha (2) with curd & pickle", l: "Baingan bharta, dal fry & 2 chapatis", d: "Margherita & roasted veggie thin-crust pizza"},
  {b: "Masala dosa with sambar & chutney", l: "Paneer butter masala, jeera rice & salad", d: "Light vegetable soup & grilled cheese sourdough"}
]
root = Card(gap: m, enter: fade) [
  Title("7-day vegetarian meal plan", subtitle: "21 balanced meals", icon: "restaurant_menu"),
  Tabs($day, labels: ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]) [
    dayCard(0), dayCard(1), dayCard(2), dayCard(3), dayCard(4), dayCard(5), dayCard(6)
  ]
]
fn dayCard(i) = Column(gap: s) [
  Item(week[i].b, overline: "Breakfast", lead: Icon("wb_twilight", tone: warning)),
  Item(week[i].l, overline: "Lunch", lead: Icon("wb_sunny", tone: primary)),
  Item(week[i].d, overline: "Dinner", lead: Icon("nights_stay", tone: secondary))
]
on change($day) -> !haptic(tick)
```
