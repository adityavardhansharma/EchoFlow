Pass the phone back and forth to play Tic-Tac-Toe with a friend—tap any empty square to place X or O.

```weave
@weave 1 id: play_ttt title: "Tic-Tac-Toe" size: full
js fn playCell(board, i, mark) = """
  const next = board.slice();
  next[i] = mark;
  return next;
"""
js fn checkWinner(b) = """
  const lines = [[0,1,2],[3,4,5],[6,7,8],[0,3,6],[1,4,7],[2,5,8],[0,4,8],[2,4,6]];
  for (const [a, c, d] of lines) {
    if (b[a] && b[a] === b[c] && b[a] === b[d]) return b[a];
  }
  return b.every(x => x !== "") ? "Draw" : null;
"""
$board = ["", "", "", "", "", "", "", "", ""]
$turn = "X"
$xWins = 0
$oWins = 0
$draws = 0
root = Card(gap: m, enter: fade) [
  Title("Tic-Tac-Toe", subtitle: statusText, icon: "tag"),
  Stat [
    Metric("Player X", $xWins, format: int, tone: primary),
    Metric("Draws", $draws, format: int, tone: muted),
    Metric("Player O", $oWins, format: int, tone: tertiary)
  ],
  Grid(cols: 3, gap: s) [
    cell(0), cell(1), cell(2),
    cell(3), cell(4), cell(5),
    cell(6), cell(7), cell(8)
  ],
  Row(gap: s) [
    Button("New round", variant: filled, icon: "refresh", w: 1/2, onTap: [!set($board, ["", "", "", "", "", "", "", "", ""]), !set($turn, "X"), !haptic(click)]),
    Button("Reset scores", variant: outlined, w: 1/2, onTap: [!set($board, ["", "", "", "", "", "", "", "", ""]), !set($turn, "X"), !set($xWins, 0), !set($oWins, 0), !set($draws, 0), !haptic(click)])
  ]
]
winner = checkWinner($board)
statusText = winner == null ? "Turn: Player {$turn}" : (winner == "Draw" ? "It's a draw!" : "Player {winner} wins!")
fn cell(i) = Surface(
  tone: $board[i] == "X" ? primary : ($board[i] == "O" ? tertiary : neutral),
  emphasis: $board[i] == "" ? low : medium,
  pad: l,
  shape: m,
  onTap: !if(winner == null and $board[i] == "", [
    !set($board, playCell($board, i, $turn)),
    !if(checkWinner(playCell($board, i, $turn)) == "X", [!inc($xWins), !confetti, !haptic(confirm)],
      !if(checkWinner(playCell($board, i, $turn)) == "O", [!inc($oWins), !confetti, !haptic(confirm)],
        !if(checkWinner(playCell($board, i, $turn)) == "Draw", [!inc($draws), !haptic(reject)], [
          !set($turn, $turn == "X" ? "O" : "X"),
          !haptic(click)
        ])
      )
    )
  ], [])
) [
  Text($board[i] == "" ? " " : $board[i], style: headlineMedium, align: center, weight: bold)
]
```
