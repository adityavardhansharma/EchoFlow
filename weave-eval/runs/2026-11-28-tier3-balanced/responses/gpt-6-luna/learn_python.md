Tap a card to flip it and reveal what each list method does.

```weave
@weave 1 id: python_lists title: "Python list methods"
root = Column(gap: m) [
  Title("6 useful list methods", subtitle: "Tap a card to reveal"),
  Grid(cols: 2, gap: m) [
    Flip(back: Text("Adds an item to the end.")) [Text("append(x)")],
    Flip(back: Text("Adds items from an iterable.")) [Text("extend(iterable)")],
    Flip(back: Text("Inserts an item at an index.")) [Text("insert(i, x)")],
    Flip(back: Text("Removes and returns the last item, or item at index.")) [Text("pop([i])")],
    Flip(back: Text("Removes the first matching value.")) [Text("remove(x)")],
    Flip(back: Text("Sorts the list in place.")) [Text("sort()")]
  ]
]
```
