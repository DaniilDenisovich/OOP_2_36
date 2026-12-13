package colonists.io;

import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Bank;
import colonists.model.Board;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.PortType;
import colonists.model.Resource;
import colonists.model.Vertex;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Сериализуемый снимок состояния партии «Колонизаторы» для сохранения в JSON
 * и последующего восстановления без потери данных и инвариантов графа.
 */
public record GameSnapshot(
        long seed,
        int victoryPointsToWin,
        int currentPlayerIndex,
        GameState.Phase phase,
        Integer winnerPlayerId,
        Integer longestRoadPlayerId,
        BoardSnapshot board,
        Map<Resource, Integer> bankSupply,
        List<PlayerSnapshot> players,
        List<Move> moveHistory
) {

    public record HexSnapshot(int id, Resource resource, int numberToken, List<Integer> vertexIds) {
    }

    public record VertexSnapshot(int id, PortType port, Integer ownerPlayerId, BuildingType building) {
    }

    public record EdgeSnapshot(int id, int vertexA, int vertexB, Integer ownerPlayerId) {
    }

    public record BoardSnapshot(
            List<HexSnapshot> hexes,
            List<VertexSnapshot> vertices,
            List<EdgeSnapshot> edges,
            int robberHexId
    ) {
    }

    public record PlayerSnapshot(int id, String name, Map<Resource, Integer> hand) {
    }

    /**
     * Формирует снимок из актуального состояния игры {@link GameState}.
     *
     * @param state состояние партии
     * @return снимок для сериализации в JSON
     */
    public static GameSnapshot fromState(GameState state) {
        Objects.requireNonNull(state, "Состояние партии не может быть null");
        Board board = state.getBoard();

        List<HexSnapshot> hexSnapshots = board.getHexes().values().stream()
                .map(h -> new HexSnapshot(h.getId(), h.getResource(), h.getNumberToken(), h.getVertexIds()))
                .toList();

        List<VertexSnapshot> vertexSnapshots = board.getVertices().values().stream()
                .map(v -> new VertexSnapshot(v.getId(), v.getPort(), v.getOwnerPlayerId(), v.getBuilding()))
                .toList();

        List<EdgeSnapshot> edgeSnapshots = board.getEdges().values().stream()
                .map(e -> new EdgeSnapshot(e.getId(), e.getVertexA(), e.getVertexB(), e.getOwnerPlayerId()))
                .toList();

        BoardSnapshot boardSnapshot = new BoardSnapshot(
                hexSnapshots,
                vertexSnapshots,
                edgeSnapshots,
                board.getRobberHexId()
        );

        Map<Resource, Integer> bankCopy = new EnumMap<>(Resource.class);
        bankCopy.putAll(state.getBank().getSupply());

        List<PlayerSnapshot> playerSnapshots = state.getPlayers().stream()
                .map(p -> {
                    Map<Resource, Integer> handCopy = new EnumMap<>(Resource.class);
                    handCopy.putAll(p.getHand());
                    return new PlayerSnapshot(p.getId(), p.getName(), handCopy);
                })
                .toList();

        return new GameSnapshot(
                state.getSeed(),
                state.getVictoryPointsToWin(),
                state.getCurrentPlayerIndex(),
                state.getPhase(),
                state.getWinnerPlayerId(),
                state.getLongestRoadPlayerId(),
                boardSnapshot,
                bankCopy,
                playerSnapshots,
                List.copyOf(state.getMoveHistory())
        );
    }

    /**
     * Восстанавливает полноценный объект {@link GameState} из снимка.
     *
     * @return восстановленное состояние партии
     */
    public GameState toGameState() {
        List<Hex> restoredHexes = new ArrayList<>(board.hexes().size());
        for (HexSnapshot hs : board.hexes()) {
            restoredHexes.add(new Hex(hs.id(), hs.resource(), hs.numberToken(), hs.vertexIds()));
        }

        List<Vertex> restoredVertices = new ArrayList<>(board.vertices().size());
        for (VertexSnapshot vs : board.vertices()) {
            Vertex vertex = new Vertex(vs.id(), vs.port());
            if (vs.ownerPlayerId() != null && vs.building() != null) {
                vertex.placeBuilding(vs.ownerPlayerId(), vs.building());
            }
            restoredVertices.add(vertex);
        }

        List<Edge> restoredEdges = new ArrayList<>(board.edges().size());
        for (EdgeSnapshot es : board.edges()) {
            Edge edge = new Edge(es.id(), es.vertexA(), es.vertexB());
            if (es.ownerPlayerId() != null) {
                edge.buildRoad(es.ownerPlayerId());
            }
            restoredEdges.add(edge);
        }

        Board restoredBoard = new Board(restoredHexes, restoredVertices, restoredEdges, board.robberHexId());

        Bank restoredBank = new Bank(0);
        if (bankSupply != null) {
            for (Map.Entry<Resource, Integer> entry : bankSupply.entrySet()) {
                if (entry.getValue() != null && entry.getValue() > 0) {
                    restoredBank.deposit(entry.getKey(), entry.getValue());
                }
            }
        }

        List<Player> restoredPlayers = new ArrayList<>(players.size());
        for (PlayerSnapshot ps : players) {
            Player player = new Player(ps.id(), ps.name());
            if (ps.hand() != null) {
                for (Map.Entry<Resource, Integer> entry : ps.hand().entrySet()) {
                    if (entry.getValue() != null && entry.getValue() > 0) {
                        player.addResource(entry.getKey(), entry.getValue());
                    }
                }
            }
            restoredPlayers.add(player);
        }

        GameState restoredState = new GameState(
                seed,
                restoredBoard,
                restoredBank,
                restoredPlayers,
                victoryPointsToWin
        );
        restoredState.setCurrentPlayerIndex(currentPlayerIndex);
        restoredState.setPhase(phase);
        restoredState.setWinnerPlayerId(winnerPlayerId);
        restoredState.setLongestRoadPlayerId(longestRoadPlayerId);

        if (moveHistory != null) {
            for (Move move : moveHistory) {
                restoredState.recordMove(move);
            }
        }
        return restoredState;
    }
}