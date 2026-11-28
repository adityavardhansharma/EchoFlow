Let’s quiz the symbols of the first ten elements.

```weave
@weave 1 id: element_symbols title: "Element symbols"
root = Column(gap: m) [Title("First 10 elements"), Quiz($answer, questions: [{q: "Hydrogen", options: ["H", "He", "Hg"], answer: "H"}, {q: "Helium", options: ["H", "He", "Li"], answer: "He"}, {q: "Lithium", options: ["Li", "Be", "B"], answer: "Li"}, {q: "Beryllium", options: ["B", "Be", "Br"], answer: "Be"}, {q: "Boron", options: ["B", "C", "Be"], answer: "B"}, {q: "Carbon", options: ["C", "Ca", "N"], answer: "C"}, {q: "Nitrogen", options: ["N", "Ne", "Na"], answer: "N"}, {q: "Oxygen", options: ["O", "Os", "F"], answer: "O"}, {q: "Fluorine", options: ["F", "Fe", "Ne"], answer: "F"}, {q: "Neon", options: ["N", "Ne", "Na"], answer: "Ne"}], onDone: !confetti)]
$answer = 0
```
