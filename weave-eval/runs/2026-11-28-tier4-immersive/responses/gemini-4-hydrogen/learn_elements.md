Here is a 10-question quiz on the chemical symbols of the first 10 elements in the periodic table.

```weave
@weave 1 id: learn_elements title: "First 10 elements quiz"
$quiz = {}
questions = [
  {q: "1. Hydrogen (atomic number 1)", options: ["H", "He", "Hy", "Hg"], answer: 0},
  {q: "2. Helium (atomic number 2)", options: ["H", "He", "Hm", "Hl"], answer: 1},
  {q: "3. Lithium (atomic number 3)", options: ["Lt", "Lm", "Li", "L"], answer: 2},
  {q: "4. Beryllium (atomic number 4)", options: ["Br", "Be", "By", "Bl"], answer: 1},
  {q: "5. Boron (atomic number 5)", options: ["B", "Bo", "Br", "Bn"], answer: 0},
  {q: "6. Carbon (atomic number 6)", options: ["Ca", "Cb", "Cn", "C"], answer: 3},
  {q: "7. Nitrogen (atomic number 7)", options: ["Ni", "Ng", "N", "Nt"], answer: 2},
  {q: "8. Oxygen (atomic number 8)", options: ["Ox", "O", "Og", "Oy"], answer: 1},
  {q: "9. Fluorine (atomic number 9)", options: ["Fl", "Fr", "F", "Fu"], answer: 2},
  {q: "10. Neon (atomic number 10)", options: ["Ne", "No", "Nn", "N"], answer: 0}
]
root = Card(gap: m, enter: fade) [
  Title("First 10 element symbols", subtitle: "Periodic table quick quiz", icon: "science"),
  Quiz($quiz, questions: questions, onDone: !confetti)
]
```
