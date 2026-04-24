import kotlin.random.Random

enum class Mark {
    X,
    O;
}

data class Position(val row: Int, val column: Int) {
    override fun toString(): String = "(${row + 1}, ${column + 1})"
}

data class Player(
    val name: String,
    val mark: Mark,
    val strategy: MoveStrategy
)

data class Board(private val cells: List<Mark?> = List(9) { null }) {
    fun markAt(position: Position): Mark? {
        require(position.row in 0..2 && position.column in 0..2) {
            "Position $position is outside of the board"
        }
        return cells[position.row * 3 + position.column]
    }

    fun availableMoves(): List<Position> = buildList {
        for (row in 0..2) {
            for (column in 0..2) {
                val position = Position(row, column)
                if (markAt(position) == null) {
                    add(position)
                }
            }
        }
    }

    fun placeMark(position: Position, mark: Mark): Board {
        require(markAt(position) == null) { "Cell $position is already occupied" }

        val nextCells = cells.toMutableList()
        nextCells[position.row * 3 + position.column] = mark
        return copy(cells = nextCells)
    }

    fun hasWinner(mark: Mark): Boolean {
        val winningLines = listOf(
            listOf(Position(0, 0), Position(0, 1), Position(0, 2)),
            listOf(Position(1, 0), Position(1, 1), Position(1, 2)),
            listOf(Position(2, 0), Position(2, 1), Position(2, 2)),
            listOf(Position(0, 0), Position(1, 0), Position(2, 0)),
            listOf(Position(0, 1), Position(1, 1), Position(2, 1)),
            listOf(Position(0, 2), Position(1, 2), Position(2, 2)),
            listOf(Position(0, 0), Position(1, 1), Position(2, 2)),
            listOf(Position(0, 2), Position(1, 1), Position(2, 0))
        )
        return winningLines.any { line -> line.all { position -> markAt(position) == mark } }
    }

    fun isFull(): Boolean = cells.none { it == null }

    fun render(): String = buildString {
        for (row in 0..2) {
            append(
                (0..2).joinToString(" | ") { column ->
                    markAt(Position(row, column))?.name ?: " "
                }
            )
            if (row < 2) {
                appendLine()
                appendLine("--+---+--")
            }
        }
    }
}

interface MoveStrategy {
    fun chooseMove(board: Board, player: Player): Position
}

class RandomMoveStrategy(
    private val random: Random
) : MoveStrategy {
    override fun chooseMove(board: Board, player: Player): Position {
        val moves = board.availableMoves()
        require(moves.isNotEmpty()) { "No legal moves left for ${player.name}" }
        return moves.random(random)
    }
}

sealed interface GameState {
    data object NotStarted : GameState
    data class Turn(val currentPlayerIndex: Int) : GameState
    data class Finished(val winner: Player?) : GameState
}

sealed interface GameEvent {
    data class GameStarted(val players: List<Player>) : GameEvent
    data class TurnStarted(val player: Player) : GameEvent
    data class MoveChosen(val player: Player, val position: Position) : GameEvent
    data class BoardUpdated(val board: Board) : GameEvent
    data class GameEnded(val winner: Player?, val board: Board) : GameEvent
}

interface GameEventSink {
    fun publish(event: GameEvent)
}

class SessionLogBuilder : GameEventSink {
    private val lines = mutableListOf<String>()

    override fun publish(event: GameEvent) {
        when (event) {
            is GameEvent.GameStarted -> {
                lines += "Started a new game of Tic-Tac-Toe"
                lines += "Players: ${event.players.joinToString { "${it.name} (${it.mark})" }}"
            }

            is GameEvent.TurnStarted -> {
                lines += "======"
                lines += "${event.player.name} makes a move"
            }

            is GameEvent.MoveChosen -> {
                lines += "${event.player.name} places ${event.player.mark} at ${event.position}"
            }

            is GameEvent.BoardUpdated -> {
                lines += event.board.render()
            }

            is GameEvent.GameEnded -> {
                lines += "======"
                lines += if (event.winner != null) {
                    "${event.winner.name} wins the game"
                } else {
                    "The game ended in a draw"
                }
                lines += "Final board:"
                lines += event.board.render()
            }
        }
    }

    fun build(): String = lines.joinToString("\n")
}

class TicTacToeGameSession(
    private val players: List<Player>,
    private val eventSink: GameEventSink
) {
    init {
        require(players.size == 2) { "Tic-Tac-Toe requires exactly two players" }
        require(players.map { it.mark }.toSet().size == players.size) {
            "Players must use different marks"
        }
    }

    private var board: Board = Board()
    private var state: GameState = GameState.NotStarted

    fun play(): GameState.Finished {
        startGame()
        while (state is GameState.Turn) {
            proceedTurn()
        }
        return state as GameState.Finished
    }

    private fun startGame() {
        check(state == GameState.NotStarted) { "Game already started" }
        state = GameState.Turn(currentPlayerIndex = 0)
        eventSink.publish(GameEvent.GameStarted(players))
    }

    private fun proceedTurn() {
        val currentState = state as? GameState.Turn
            ?: error("Cannot proceed turn when the game is not running")

        val player = players[currentState.currentPlayerIndex]
        eventSink.publish(GameEvent.TurnStarted(player))

        val move = player.strategy.chooseMove(board, player)
        board = board.placeMark(move, player.mark)

        eventSink.publish(GameEvent.MoveChosen(player, move))
        eventSink.publish(GameEvent.BoardUpdated(board))

        state = when {
            board.hasWinner(player.mark) -> {
                GameState.Finished(player).also {
                    eventSink.publish(GameEvent.GameEnded(player, board))
                }
            }

            board.isFull() -> {
                GameState.Finished(winner = null).also {
                    eventSink.publish(GameEvent.GameEnded(winner = null, board = board))
                }
            }

            else -> GameState.Turn(currentPlayerIndex = (currentState.currentPlayerIndex + 1) % players.size)
        }
    }
}

val random = Random(24)
val sessionLog = SessionLogBuilder()
val session = TicTacToeGameSession(
    players = listOf(
        Player(name = "Leonid", mark = Mark.X, strategy = RandomMoveStrategy(random)),
        Player(name = "Katya", mark = Mark.O, strategy = RandomMoveStrategy(random))
    ),
    eventSink = sessionLog
)

session.play()
println(sessionLog.build())
