package colonists.engine;

import colonists.model.Board;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.Vertex;

import java.util.List;
import java.util.Objects;

/**
 * Сервис повторного воспроизведения партии (Replay) из сохранённого журнала ходов
 * с тем же зерном генератора случайных чисел и проверкой идентичности итогового состояния.
 */
public class GameReplayService {

    /**
     * Воспроизводит партию с нуля по заданному {@code seed}, списку имён игроков,
     * целевому числу очков и журналу выполненных ходов.
     *
     * @param seed               зерно генератора случайных чисел
     * @param playerNames        имена игроков в исходном порядке
     * @param victoryPointsToWin победные очки для победы
     * @param moves              последовательность ходов из журнала
     * @return экземпляр {@link GameEngine} после прогона всех ходов
     */
    public GameEngine replay(long seed, List<String> playerNames, int victoryPointsToWin, List<Move> moves) {
        Objects.requireNonNull(playerNames, "Список имён игроков не может быть null");
        Objects.requireNonNull(moves, "Список ходов не может быть null");

        GameEngine engine = new GameEngine(seed, playerNames, victoryPointsToWin);
        for (Move move : moves) {
            engine.applyMove(move);
        }
        return engine;
    }

    /**
     * Воспроизводит партию с нуля на основе сохранённого (например, загруженного из JSON) состояния.
     *
     * @param savedState сохранённое состояние партии
     * @return экземпляр {@link GameEngine}, воспроизведённый по журналу ходов
     */
    public GameEngine replay(GameState savedState) {
        Objects.requireNonNull(savedState, "Сохранённое состояние не может быть null");
        List<String> names = savedState.getPlayers().stream()
                .map(Player::getName)
                .toList();
        return replay(
                savedState.getSeed(),
                names,
                savedState.getVictoryPointsToWin(),
                savedState.getMoveHistory()
        );
    }

    /**
     * Проверяет, что два состояния партии полностью совпадают по всем параметрам поля,
     * банка, игроков, фазы, бонуса «Самая длинная дорога» и журнала ходов.
     *
     * @param first  первое состояние партии
     * @param second второе состояние партии
     * @return {@code true}, если состояния полностью идентичны
     */
    public boolean statesMatch(GameState first, GameState second) {
        Objects.requireNonNull(first, "Первое состояние не может быть null");
        Objects.requireNonNull(second, "Второе состояние не может быть null");

        if (first.getSeed() != second.getSeed()
                || first.getVictoryPointsToWin() != second.getVictoryPointsToWin()
                || first.getCurrentPlayerIndex() != second.getCurrentPlayerIndex()
                || first.getPhase() != second.getPhase()
                || !Objects.equals(first.getWinnerPlayerId(), second.getWinnerPlayerId())
                || !Objects.equals(first.getLongestRoadPlayerId(), second.getLongestRoadPlayerId())
                || !Objects.equals(first.getMoveHistory(), second.getMoveHistory())
                || !Objects.equals(first.getBank().getSupply(), second.getBank().getSupply())) {
            return false;
        }

        List<Player> players1 = first.getPlayers();
        List<Player> players2 = second.getPlayers();
        if (players1.size() != players2.size()) {
            return false;
        }
        for (int i = 0; i < players1.size(); i++) {
            Player p1 = players1.get(i);
            Player p2 = players2.get(i);
            if (p1.getId() != p2.getId()
                    || !Objects.equals(p1.getName(), p2.getName())
                    || !Objects.equals(p1.getHand(), p2.getHand())) {
                return false;
            }
        }

        return boardsMatch(first.getBoard(), second.getBoard());
    }

    private boolean boardsMatch(Board b1, Board b2) {
        if (b1.getRobberHexId() != b2.getRobberHexId()
                || b1.getHexes().size() != b2.getHexes().size()
                || b1.getVertices().size() != b2.getVertices().size()
                || b1.getEdges().size() != b2.getEdges().size()) {
            return false;
        }

        for (int hexId : b1.getHexes().keySet()) {
            Hex h1 = b1.getHex(hexId);
            Hex h2 = b2.getHex(hexId);
            if (h1.getResource() != h2.getResource()
                    || h1.getNumberToken() != h2.getNumberToken()
                    || !Objects.equals(h1.getVertexIds(), h2.getVertexIds())) {
                return false;
            }
        }

        for (int vertexId : b1.getVertices().keySet()) {
            Vertex v1 = b1.getVertex(vertexId);
            Vertex v2 = b2.getVertex(vertexId);
            if (v1.getPort() != v2.getPort()
                    || !Objects.equals(v1.getOwnerPlayerId(), v2.getOwnerPlayerId())
                    || v1.getBuilding() != v2.getBuilding()) {
                return false;
            }
        }

        for (int edgeId : b1.getEdges().keySet()) {
            Edge e1 = b1.getEdge(edgeId);
            Edge e2 = b2.getEdge(edgeId);
            if (e1.getVertexA() != e2.getVertexA()
                    || e1.getVertexB() != e2.getVertexB()
                    || !Objects.equals(e1.getOwnerPlayerId(), e2.getOwnerPlayerId())) {
                return false;
            }
        }

        return true;
    }
}