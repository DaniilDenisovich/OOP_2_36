package colonists.test;

import colonists.bot.BotStrategy;
import colonists.bot.GreedyScoreStrategy;
import colonists.bot.ScarceResourceStrategy;
import colonists.cli.SimpleBotController;
import colonists.engine.GameEngine;
import colonists.engine.GameReplayService;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.event.GameEvent;
import colonists.io.GameStorage;
import colonists.model.Board;
import colonists.model.BoardFactory;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.Resource;
import colonists.model.Vertex;
import colonists.tournament.MatchResult;
import colonists.tournament.StrategyStats;
import colonists.tournament.TournamentReport;
import colonists.tournament.TournamentRunner;
import colonists.tournament.TournamentStatistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StageThreeFeaturesTest {

    @Test
    void longestRoadCalculatesLinearBranchingAndCyclePaths() {
        Board board = new BoardFactory().createStandardBoard(new Random(42L));

        // 1. Цикл из 6 рёбер вокруг гекса #0 + 1 ответвление = 7 последовательных рёбер
        Hex centerHex = board.getHex(0);
        List<Integer> hexVertices = centerHex.getVertexIds();
        Set<Integer> cycleEdgeIds = new HashSet<>();

        for (int i = 0; i < 6; i++) {
            int a = hexVertices.get(i);
            int b = hexVertices.get((i + 1) % 6);
            Edge edge = findEdgeBetween(board, a, b);
            edge.buildRoad(1);
            cycleEdgeIds.add(edge.getId());
        }
        assertEquals(6, board.calculateLongestRoadLength(1));

        // Добавляем 1 ребро-хвост, выходящее из первой вершины цикла
        int startVertex = hexVertices.get(0);
        Edge tailEdge = board.getIncidentEdgeIds(startVertex).stream()
                .map(board::getEdge)
                .filter(e -> !cycleEdgeIds.contains(e.getId()))
                .findFirst()
                .orElseThrow();
        tailEdge.buildRoad(1);

        assertEquals(7, board.calculateLongestRoadLength(1));
    }

    @Test
    void longestRoadBlockedByOpponentSettlementBreaksChain() {
        Board board = new BoardFactory().createStandardBoard(new Random(42L));
        List<Integer> vertexPath = findVertexPath(board, 6, Set.of());
        assertEquals(6, vertexPath.size());

        // 5 последовательных рёбер игрока #1
        for (int i = 0; i < 5; i++) {
            Edge edge = findEdgeBetween(board, vertexPath.get(i), vertexPath.get(i + 1));
            edge.buildRoad(1);
        }
        assertEquals(5, board.calculateLongestRoadLength(1));

        // Соперник #2 ставит поселение в середине цепи (разбивает 5 рёбер на участки длиной 2 и 3)
        int middleVertexId = vertexPath.get(2);
        board.getVertex(middleVertexId).placeBuilding(2, BuildingType.SETTLEMENT);

        assertEquals(3, board.calculateLongestRoadLength(1));
    }

    @Test
    void longestRoadBonusAwardedAndStolenInGameEngine() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"), 15);
        enterMainActionsPhase(engine);

        Board board = engine.getState().getBoard();
        Player p1 = engine.getState().getPlayerById(1);
        Player p2 = engine.getState().getPlayerById(2);

        Vertex p1Start = findOwnedSettlement(board, 1);
        List<Integer> p1Vertices = extendVertexPathFrom(board, p1Start.getId(), 6, Set.of());
        assertEquals(6, p1Vertices.size());

        Set<Integer> reservedForP1 = new HashSet<>(p1Vertices);
        Vertex p2Start = findOwnedSettlement(board, 2);
        List<Integer> p2Vertices = extendVertexPathFrom(board, p2Start.getId(), 8, reservedForP1);
        assertEquals(8, p2Vertices.size());

        int p1BasePoints = engine.calculateVictoryPoints(1);

        // Игрок #1 строит цепь дорог длиной >= 5 -> получает бонус +2 очка
        List<GameEvent> allEventsP1 = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Edge e = findEdgeBetween(board, p1Vertices.get(i), p1Vertices.get(i + 1));
            if (!e.isOccupied()) {
                grantResources(p1, BuildingType.ROAD.getCost());
                allEventsP1.addAll(engine.applyMove(new Move.BuildRoad(1, e.getId())));
            }
        }
        int p1RoadLen = board.calculateLongestRoadLength(1);
        assertTrue(p1RoadLen >= 5);
        assertEquals(1, engine.getState().getLongestRoadPlayerId());
        assertEquals(p1BasePoints + 2, engine.calculateVictoryPoints(1));
        assertTrue(allEventsP1.stream().anyMatch(ev -> ev instanceof GameEvent.LongestRoadChanged));

        // Передаём ход игроку #2
        endTurnAndEnterMainActions(engine);

        int p2BasePoints = engine.calculateVictoryPoints(2);
        List<GameEvent> allEventsP2 = new ArrayList<>();

        // Игрок #2 строит дороги, пока не сравняется с рекордом игрока #1 (при равенстве бонус не переходит)
        int edgeIdx = 0;
        while (board.calculateLongestRoadLength(2) < p1RoadLen && edgeIdx + 1 < p2Vertices.size()) {
            Edge e = findEdgeBetween(board, p2Vertices.get(edgeIdx), p2Vertices.get(edgeIdx + 1));
            if (!e.isOccupied()) {
                grantResources(p2, BuildingType.ROAD.getCost());
                allEventsP2.addAll(engine.applyMove(new Move.BuildRoad(2, e.getId())));
            }
            edgeIdx++;
        }
        assertEquals(p1RoadLen, board.calculateLongestRoadLength(2));
        assertEquals(1, engine.getState().getLongestRoadPlayerId(),
                "При равенстве длины дороги бонус должен оставаться у текущего владельца");

        // Игрок #2 строит ещё 1 дорогу, строго превосходя рекорд игрока #1 -> перехватывает бонус +2 очка
        Edge overtakingEdge = findEdgeBetween(board, p2Vertices.get(edgeIdx), p2Vertices.get(edgeIdx + 1));
        grantResources(p2, BuildingType.ROAD.getCost());
        allEventsP2.addAll(engine.applyMove(new Move.BuildRoad(2, overtakingEdge.getId())));

        assertTrue(board.calculateLongestRoadLength(2) > p1RoadLen);
        assertEquals(2, engine.getState().getLongestRoadPlayerId());
        assertEquals(p1BasePoints, engine.calculateVictoryPoints(1));
        assertEquals(p2BasePoints + 2, engine.calculateVictoryPoints(2));
        assertTrue(allEventsP2.stream().anyMatch(ev -> ev instanceof GameEvent.LongestRoadChanged));
    }

    @Test
    void longestRoadBonusCanTriggerImmediateVictory() {
        GameEngine engine = new GameEngine(42L, List.of("P1", "P2"), 4);
        enterMainActionsPhase(engine);

        Board board = engine.getState().getBoard();
        Player p1 = engine.getState().getPlayerById(1);
        Vertex p1Start = findOwnedSettlement(board, 1);

        List<Integer> p1Vertices = extendVertexPathFrom(board, p1Start.getId(), 6, Set.of());
        assertEquals(6, p1Vertices.size());

        // У игрока #1 уже 2 очка за стартовые поселения; достижение 5 дорог даст ещё +2 очка = 4 (победа)
        for (int i = 0; i < 5; i++) {
            Edge e = findEdgeBetween(board, p1Vertices.get(i), p1Vertices.get(i + 1));
            if (!e.isOccupied() && engine.getState().getPhase() != GameState.Phase.FINISHED) {
                grantResources(p1, BuildingType.ROAD.getCost());
                engine.applyMove(new Move.BuildRoad(1, e.getId()));
            }
        }

        assertEquals(GameState.Phase.FINISHED, engine.getState().getPhase());
        assertEquals(1, engine.getState().getWinnerPlayerId());
        assertEquals(4, engine.calculateVictoryPoints(1));
    }

    @Test
    void jsonRoundTripPreservesFullGameStateAndGraphInvariants(@TempDir Path tempDir) {
        GameEngine engine = runSmartBotGame(101L, 6);
        GameState original = engine.getState();

        GameStorage storage = new GameStorage();
        String json = storage.toJson(original);
        assertTrue(json.contains("\"seed\" : 101"));
        assertTrue(json.contains("\"SetupSettlementAndRoad\""));

        Path saveFile = tempDir.resolve("saved-catan-match.json");
        storage.saveToFile(original, saveFile);

        GameState restored = storage.loadFromFile(saveFile);
        GameReplayService replayService = new GameReplayService();

        assertTrue(replayService.statesMatch(original, restored),
                "Состояние партии после сохранения и загрузки из JSON должно полностью совпадать с оригиналом");
        assertEquals(original.getBoard().calculateLongestRoadLength(1),
                restored.getBoard().calculateLongestRoadLength(1));
    }

    @Test
    void replayFromMoveHistoryReproducesExactGameState() {
        GameEngine originalEngine = runSmartBotGame(303L, 6);
        GameState originalState = originalEngine.getState();

        GameStorage storage = new GameStorage();
        GameState loadedState = storage.fromJson(storage.toJson(originalState));

        GameReplayService replayService = new GameReplayService();
        GameEngine replayedEngine = replayService.replay(loadedState);

        assertTrue(replayService.statesMatch(originalState, replayedEngine.getState()),
                "Повтор партии по журналу ходов и seed должен воспроизвести абсолютно идентичное состояние");
    }

    @Test
    void greedyScoreStrategyPrefersCityUpgradeAndReachesVictory() {
        GreedyScoreStrategy greedy = new GreedyScoreStrategy();
        GameEngine engine = new GameEngine(42L, List.of("Greedy", "Basic"), 6);
        enterMainActionsPhase(engine);

        Player p1 = engine.getState().getPlayerById(1);
        grantResources(p1, BuildingType.CITY.getCost());

        Move chosen = greedy.chooseMove(engine.getState(), p1);
        assertTrue(chosen instanceof Move.BuildCity,
                "Жадная по очкам стратегия должна в первую очередь улучшать поселение до города");

        GameEngine fullMatch = runSmartBotGame(555L, 8);
        assertEquals(GameState.Phase.FINISHED, fullMatch.getState().getPhase());
        assertNotNull(fullMatch.getState().getWinnerPlayerId());
    }

    @Test
    void scarceResourceStrategyEvaluatesDeficitAndTradesForMissingResource() {
        ScarceResourceStrategy scarce = new ScarceResourceStrategy();
        GameEngine engine = new GameEngine(42L, List.of("Scarce", "Basic"), 10);
        enterMainActionsPhase(engine);

        Player p1 = engine.getState().getPlayerById(1);
        for (Resource r : Resource.values()) {
            int cnt = p1.getResourceCount(r);
            if (cnt > 0) {
                p1.removeResource(r, cnt);
            }
        }
        p1.addResource(Resource.SHEEP, 8);

        Map<Resource, Integer> scores = scarce.calculateScarcityScores(engine.getState().getBoard(), p1);
        assertTrue(scores.get(Resource.ORE) > scores.get(Resource.SHEEP),
                "Дефицит отсутствующей руды должен быть выше, чем избыточной шерсти");

        Move move = scarce.chooseMove(engine.getState(), p1);
        assertTrue(move instanceof Move.TradeWithBankOrPort trade
                        && trade.giveResource() == Resource.SHEEP
                        && trade.receiveResource() != Resource.SHEEP,
                "Стратегия по дефицитному ресурсу должна обменивать избыток шерсти на дефицитный ресурс");
    }

    @Test
    void smartBotsDiscardHalfCardsAndMoveRobberAwayFromOwnBuildings() {
        BotStrategy greedy = new GreedyScoreStrategy();
        BotStrategy scarce = new ScarceResourceStrategy();

        GameEngine engine = new GameEngine(42L, List.of("Greedy", "Scarce"), 10);
        enterMainActionsPhase(engine);

        Player p1 = engine.getState().getPlayerById(1);
        Player p2 = engine.getState().getPlayerById(2);
        p1.addResource(Resource.WOOD, 4);
        p1.addResource(Resource.SHEEP, 6);
        p2.addResource(Resource.ORE, 5);
        p2.addResource(Resource.BRICK, 5);

        // 1. Проверяем умный сброс половины карт при выпадении 7
        engine.getState().setPhase(GameState.Phase.DISCARD_ON_SEVEN);
        Move greedyDiscardMove = greedy.chooseMove(engine.getState(), p1);
        assertTrue(greedyDiscardMove instanceof Move.DiscardCards);
        int greedyDiscarded = ((Move.DiscardCards) greedyDiscardMove).cardsToDiscard().values().stream()
                .mapToInt(Integer::intValue)
                .sum();
        assertEquals(p1.getTotalCards() / 2, greedyDiscarded);

        Move scarceDiscardMove = scarce.chooseMove(engine.getState(), p2);
        assertTrue(scarceDiscardMove instanceof Move.DiscardCards);
        int scarceDiscarded = ((Move.DiscardCards) scarceDiscardMove).cardsToDiscard().values().stream()
                .mapToInt(Integer::intValue)
                .sum();
        assertEquals(p2.getTotalCards() / 2, scarceDiscarded);

        // 2. Проверяем перемещение разбойника на другой гекс для обеих стратегий
        engine.getState().setPhase(GameState.Phase.MOVE_ROBBER);
        int currentRobberHex = engine.getState().getBoard().getRobberHexId();

        Move greedyRobber = greedy.chooseMove(engine.getState(), p1);
        assertTrue(greedyRobber instanceof Move.MoveRobber);
        assertNotEquals(currentRobberHex, ((Move.MoveRobber) greedyRobber).targetHexId());

        Move scarceRobber = scarce.chooseMove(engine.getState(), p2);
        assertTrue(scarceRobber instanceof Move.MoveRobber);
        assertNotEquals(currentRobberHex, ((Move.MoveRobber) scarceRobber).targetHexId());
    }

    @Test
    void tournamentSequentialAndParallelProduceIdenticalResults() {
        List<BotStrategy> strategies = List.of(
                new GreedyScoreStrategy(),
                new ScarceResourceStrategy(),
                new GreedyScoreStrategy()
        );

        TournamentRunner runner = new TournamentRunner(strategies, 10, 2500);
        List<MatchResult> sequential = runner.runSequential(1000L, 20);
        List<MatchResult> parallel = runner.runParallel(1000L, 20, 4);

        assertEquals(20, sequential.size());
        assertEquals(sequential, parallel,
                "Однопоточный и многопоточный прогоны турнира с одинаковыми seed должны полностью совпадать");
    }

    @Test
    void hundredGamesTournamentProducesValidStreamApiStatistics() {
        List<BotStrategy> strategies = List.of(
                new GreedyScoreStrategy(),
                new ScarceResourceStrategy(),
                new GreedyScoreStrategy()
        );

        TournamentRunner runner = new TournamentRunner(strategies);
        List<MatchResult> results = runner.runParallel(7000L, TournamentRunner.DEFAULT_TOURNAMENT_GAMES, 4);

        TournamentStatistics statistics = new TournamentStatistics();
        TournamentReport report = statistics.analyze(results);

        assertEquals(100, report.totalMatches());
        assertTrue(report.finishedMatches() >= 95,
                "Подавляющее большинство из 100 турнирных партий должно доходить до победы");
        assertEquals(2, report.leaderboard().size());

        long totalAppearances = report.leaderboard().stream()
                .mapToLong(StrategyStats::gamesPlayed)
                .sum();
        assertEquals(300L, totalAppearances);

        StrategyStats first = report.leaderboard().get(0);
        StrategyStats second = report.leaderboard().get(1);
        assertTrue(first.winRatePercent() >= second.winRatePercent());

        String formattedTable = statistics.formatTable(report);
        assertTrue(formattedTable.contains("ТУРНИРНАЯ ТАБЛИЦА РЕЗУЛЬТАТОВ"));
        assertTrue(formattedTable.contains("GreedyScore"));
        assertTrue(formattedTable.contains("ScarceResource"));
    }

    @Test
    void invalidInputsInStorageAndTournamentThrowExceptions() {
        GameStorage storage = new GameStorage();
        assertThrows(UncheckedIOException.class, () -> storage.fromJson("{broken-json"));

        List<BotStrategy> twoBots = List.of(new GreedyScoreStrategy(), new ScarceResourceStrategy());
        TournamentRunner runner = new TournamentRunner(twoBots);
        assertThrows(IllegalArgumentException.class, () -> runner.runSequential(1L, 0));
        assertThrows(IllegalArgumentException.class, () -> runner.runParallel(1L, 5, 0));
        assertThrows(IllegalArgumentException.class, () -> new TournamentRunner(List.of(new GreedyScoreStrategy())));
    }

    private void enterMainActionsPhase(GameEngine engine) {
        SimpleBotController bot = new SimpleBotController();
        while (engine.getState().getPhase() == GameState.Phase.INITIAL_SETUP) {
            Player actor = engine.getState().getPlayerById(engine.getExpectedActorId());
            engine.applyMove(bot.chooseMove(engine.getState(), actor));
        }
        advanceRollToMainActions(engine);
    }

    private void endTurnAndEnterMainActions(GameEngine engine) {
        int currentId = engine.getState().getCurrentPlayer().getId();
        engine.applyMove(new Move.EndTurn(currentId));
        advanceRollToMainActions(engine);
    }

    private void advanceRollToMainActions(GameEngine engine) {
        int currentId = engine.getState().getCurrentPlayer().getId();
        engine.applyMove(new Move.RollDice(currentId));

        SimpleBotController bot = new SimpleBotController();
        while (engine.getState().getPhase() == GameState.Phase.DISCARD_ON_SEVEN) {
            Player discarder = engine.getState().getPlayerById(engine.getExpectedActorId());
            engine.applyMove(bot.chooseMove(engine.getState(), discarder));
        }
        if (engine.getState().getPhase() == GameState.Phase.MOVE_ROBBER) {
            int currentRobber = engine.getState().getBoard().getRobberHexId();
            int targetHex = engine.getState().getBoard().getHexes().keySet().stream()
                    .filter(id -> id != currentRobber)
                    .findFirst()
                    .orElseThrow();
            engine.applyMove(new Move.MoveRobber(currentId, targetHex, null));
        }
    }

    private GameEngine runSmartBotGame(long seed, int pointsToWin) {
        BotStrategy greedy = new GreedyScoreStrategy();
        BotStrategy scarce = new ScarceResourceStrategy();
        GameEngine engine = new GameEngine(seed, List.of("Greedy", "Scarce", "Basic"), pointsToWin);
        Map<Integer, BotStrategy> strategies = Map.of(
                1, greedy,
                2, scarce,
                3, greedy
        );

        int steps = 0;
        while (engine.getState().getPhase() != GameState.Phase.FINISHED && steps < 2500) {
            int actorId = engine.getExpectedActorId();
            Player actor = engine.getState().getPlayerById(actorId);
            engine.applyMove(strategies.get(actorId).chooseMove(engine.getState(), actor));
            steps++;
        }
        return engine;
    }

    private void grantResources(Player player, Map<Resource, Integer> cost) {
        for (Map.Entry<Resource, Integer> entry : cost.entrySet()) {
            player.addResource(entry.getKey(), entry.getValue());
        }
    }

    private Vertex findOwnedSettlement(Board board, int playerId) {
        return board.getVertices().values().stream()
                .filter(v -> Integer.valueOf(playerId).equals(v.getOwnerPlayerId())
                        && v.getBuilding() == BuildingType.SETTLEMENT)
                .findFirst()
                .orElseThrow();
    }

    private Edge findEdgeBetween(Board board, int vertexA, int vertexB) {
        for (int edgeId : board.getIncidentEdgeIds(vertexA)) {
            Edge edge = board.getEdge(edgeId);
            if (edge.connects(vertexB)) {
                return edge;
            }
        }
        throw new IllegalStateException("Ребро между узлами " + vertexA + " и " + vertexB + " не найдено");
    }

    private List<Integer> findVertexPath(Board board, int targetVerticesCount, Set<Integer> forbiddenVertices) {
        for (int startId : board.getVertices().keySet()) {
            if (forbiddenVertices.contains(startId)) {
                continue;
            }
            List<Integer> path = extendVertexPathFrom(board, startId, targetVerticesCount, forbiddenVertices);
            if (path.size() == targetVerticesCount) {
                return path;
            }
        }
        return List.of();
    }

    private List<Integer> extendVertexPathFrom(Board board,
                                               int startVertexId,
                                               int targetVerticesCount,
                                               Set<Integer> forbiddenVertices) {
        List<Integer> current = new ArrayList<>();
        current.add(startVertexId);
        if (dfsVertexPath(board, startVertexId, targetVerticesCount, forbiddenVertices, current)) {
            return current;
        }
        return List.of();
    }

    private boolean dfsVertexPath(Board board,
                                  int currentVertexId,
                                  int targetVerticesCount,
                                  Set<Integer> forbiddenVertices,
                                  List<Integer> path) {
        if (path.size() == targetVerticesCount) {
            return true;
        }
        for (int nextId : board.getAdjacentVertexIds(currentVertexId)) {
            if (path.contains(nextId) || forbiddenVertices.contains(nextId)) {
                continue;
            }
            Vertex v = board.getVertex(nextId);
            if (v.isOccupied()) {
                continue;
            }
            Edge edge = findEdgeBetween(board, currentVertexId, nextId);
            if (edge.isOccupied()) {
                continue;
            }
            path.add(nextId);
            if (dfsVertexPath(board, nextId, targetVerticesCount, forbiddenVertices, path)) {
                return true;
            }
            path.remove(path.size() - 1);
        }
        return false;
    }
}