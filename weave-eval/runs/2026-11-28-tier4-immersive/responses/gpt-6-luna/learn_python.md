Flip through six useful Python list methods:

```weave
@weave 1 id: list_methods title: "Python list methods"
$card = 0
root = Flashcards($card, cards: [
  {front: "append(x)", back: "Add x to the end of the list."},
  {front: "extend(iterable)", back: "Add every item from an iterable."},
  {front: "insert(i, x)", back: "Insert x before index i."},
  {front: "remove(x)", back: "Remove the first item equal to x."},
  {front: "pop([i])", back: "Remove and return item i; defaults to the last."},
  {front: "sort()", back: "Sort the list in place."}
])
```
