package colonists.engine;

import colonists.model.Bank;
import colonists.model.Board;
import colonists.model.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Текущее состояние партии: поле, банк, игроки, активный игрок, фаза,
 * владелец бонуса «Самая длинная дорога» и журнал ходов.
 */
public class GameState {

    public enum Phase {
        INITIAL_SETUP,
        ROLL_DICE,
        DISCARD_ON_SEVEN,
        MOVE_ROBBER,
        MAIN_ACTIONS,
        FINISHED
    }

    private final long seed;
    private final Board board;
    private final Bank bank;
    private final List<Player> players;
    private final int victoryPointsToWin;

    private int currentPlayerIndex;
    private Phase phase;
    private Integer winnerPlayerId;
    private Integer longestRoadPlayerId;
    private final List<Move> moveHistory = new ArrayList<>();

    public GameState(long seed, Board board, Bank bank, List<Player> players, int victoryPointsToWin) {
        if (victoryPointsToWin <= 0) {
            throw new IllegalArgumentException("Целевое число очков должно быть положительным");
        }
        this.seed = seed;
        this.board = Objects.requireNonNull(board, "Поле не может быть null");
        this.bank = Objects.requireNonNull(bank, "Банк не может быть null");
        this.players = List.copyOf(Objects.requireNonNull(players, "Список игроков не может быть null"));
        if (this.players.size() < 2) {
            throw new IllegalArgumentException("Для игры нужно минимум 2 игрока");
        }
        this.victoryPointsToWin = victoryPointsToWin;
        this.currentPlayerIndex = 0;
        this.phase = Phase.INITIAL_SETUP;
    }

    public long getSeed() {
        return seed;
    }

    public Board getBoard() {
        return board;
    }

    public Bank getBank() {
        return bank;
    }

    public List<Player> getPlayers() {
        return Collections.unmodifiableList(players);
    }

    public int getVictoryPointsToWin() {
        return victoryPointsToWin;
    }

    public int getCurrentPlayerIndex() {
        return currentPlayerIndex;
    }

    public void setCurrentPlayerIndex(int currentPlayerIndex) {
        if (currentPlayerIndex < 0 || currentPlayerIndex >= players.size()) {
            throw new IllegalArgumentException("Некорректный индекс игрока: " + currentPlayerIndex);
        }
        this.currentPlayerIndex = currentPlayerIndex;
    }

    public Player getCurrentPlayer() {
        return players.get(currentPlayerIndex);
    }

    public Player getPlayerById(int playerId) {
        for (Player player : players) {
            if (player.getId() == playerId) {
                return player;
            }
        }
        throw new IllegalArgumentException("Игрок не найден: #" + playerId);
    }

    public Phase getPhase() {
        return phase;
    }

    public void setPhase(Phase phase) {
        this.phase = Objects.requireNonNull(phase, "Фаза игры не может быть null");
    }

    public Integer getWinnerPlayerId() {
        return winnerPlayerId;
    }

    public void setWinnerPlayerId(Integer winnerPlayerId) {
        this.winnerPlayerId = winnerPlayerId;
    }

    public Integer getLongestRoadPlayerId() {
        return longestRoadPlayerId;
    }

    public void setLongestRoadPlayerId(Integer longestRoadPlayerId) {
        this.longestRoadPlayerId = longestRoadPlayerId;
    }

    public void recordMove(Move move) {
        moveHistory.add(Objects.requireNonNull(move, "Ход не может быть null"));
    }

    public List<Move> getMoveHistory() {
        return Collections.unmodifiableList(moveHistory);
    }
}