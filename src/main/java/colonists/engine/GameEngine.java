package colonists.engine;

import colonists.event.GameEvent;
import colonists.exception.InvalidMoveException;
import colonists.model.Bank;
import colonists.model.Board;
import colonists.model.BoardFactory;
import colonists.model.BuildingType;
import colonists.model.Edge;
import colonists.model.Hex;
import colonists.model.Player;
import colonists.model.PortType;
import colonists.model.Resource;
import colonists.model.Vertex;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/**
 * Ядро правил игры «Колонизаторы».
 * Не обращается к консоли напрямую: принимает ходы {@link Move}, валидирует их,
 * обновляет {@link GameState} и возвращает список событий {@link GameEvent}.
 */
public class GameEngine {

    public static final int DEFAULT_VICTORY_POINTS = 10;
    public static final int BANK_TRADE_RATE = 4;

    private final Random random;
    private final GameState state;

    // Порядок игроков на этапе начальной расстановки («змейкой»)
    private final List<Integer> setupOrder;
    private int setupStepIndex;
    private int setupSettlementsPlaced;

    // Игроки, которым ещё нужно сбросить половину руки при выпадении 7
    private final Set<Integer> pendingDiscardPlayerIds = new LinkedHashSet<>();

    /**
     * Создаёт новую партию с заданным зерном генератора случайных чисел.
     *
     * @param seed        зерно для детерминированного генератора случайных чисел
     * @param playerNames имена участников партии (от 2 до 4 игроков)
     */
    public GameEngine(long seed, List<String> playerNames) {
        this(seed, playerNames, DEFAULT_VICTORY_POINTS);
    }

    /**
     * Создаёт новую партию с заданным зерном и целевым числом победных очков.
     *
     * @param seed             зерно для генератора случайных чисел
     * @param playerNames      имена участников партии (от 2 до 4 игроков)
     * @param victoryPointsToWin победные очки для победы
     */
    public GameEngine(long seed, List<String> playerNames, int victoryPointsToWin) {
        Objects.requireNonNull(playerNames, "Список имён игроков не может быть null");
        if (playerNames.size() < 2 || playerNames.size() > 4) {
            throw new IllegalArgumentException("Число игроков должно быть от 2 до 4: " + playerNames.size());
        }

        this.random = new Random(seed);
        Board board = new BoardFactory().createStandardBoard(this.random);
        Bank bank = new Bank();

        List<Player> players = new ArrayList<>();
        for (int i = 0; i < playerNames.size(); i++) {
            players.add(new Player(i + 1, playerNames.get(i)));
        }

        this.state = new GameState(seed, board, bank, players, victoryPointsToWin);
        this.setupOrder = buildSnakeSetupOrder(players.size());
        this.setupStepIndex = 0;
        this.setupSettlementsPlaced = 0;
        this.state.setCurrentPlayerIndex(playerIndexById(setupOrder.get(0)));
    }

    /**
     * Возвращает текущее состояние партии.
     *
     * @return состояние игры
     */
    public GameState getState() {
        return state;
    }

    /**
     * Возвращает стартовое событие начала партии.
     *
     * @return событие старта игры
     */
    public GameEvent startGameEvent() {
        return new GameEvent.GameStarted(state.getPlayers().size(), state.getSeed(), Instant.now());
    }

    /**
     * Подсчитывает текущие победные очки игрока по его поселениям и городам.
     *
     * @param playerId ID игрока
     * @return количество победных очков
     */
    public int calculateVictoryPoints(int playerId) {
        state.getPlayerById(playerId);
        int points = 0;
        for (Vertex vertex : state.getBoard().getVertices().values()) {
            if (Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId()) && vertex.getBuilding() != null) {
                points += vertex.getBuilding().getVictoryPoints();
            }
        }
        return points;
    }

    /**
     * Возвращает лучший доступный курс обмена для указанного ресурса игрока
     * (4 для банка, либо 2/3 при наличии постройки на подходящем порту).
     *
     * @param playerId     ID игрока
     * @param giveResource отдаваемый ресурс
     * @return курс обмена (количество карт giveResource за 1 карту другого ресурса)
     */
    public int getBestTradeRate(int playerId, Resource giveResource) {
        state.getPlayerById(playerId);
        Objects.requireNonNull(giveResource, "Отдаваемый ресурс не может быть null");

        int bestRate = BANK_TRADE_RATE;
        for (PortType port : getPlayerPorts(playerId)) {
            if (port.supports(giveResource) && port.getRate() < bestRate) {
                bestRate = port.getRate();
            }
        }
        return bestRate;
    }

    /**
     * Возвращает порт, через который игрок получит лучший курс для {@code giveResource},
     * или {@code null}, если выгоднее (или доступно только) обмен с банком 4:1.
     *
     * @param playerId     ID игрока
     * @param giveResource отдаваемый ресурс
     * @return подходящий порт или null
     */
    public PortType findBestPortForResource(int playerId, Resource giveResource) {
        state.getPlayerById(playerId);
        Objects.requireNonNull(giveResource, "Отдаваемый ресурс не может быть null");

        int bestRate = BANK_TRADE_RATE;
        PortType bestPort = null;
        for (PortType port : getPlayerPorts(playerId)) {
            if (port.supports(giveResource) && port.getRate() < bestRate) {
                bestRate = port.getRate();
                bestPort = port;
            }
        }
        return bestPort;
    }

    /**
     * Выполняет ход игрока согласно текущим правилам и фазе игры.
     *
     * @param move ход игрока
     * @return список произошедших событий
     * @throws InvalidMoveException если ход нарушает правила игры
     */
    public List<GameEvent> applyMove(Move move) {
        Objects.requireNonNull(move, "Ход не может быть null");
        if (state.getPhase() == GameState.Phase.FINISHED) {
            throw new InvalidMoveException("Партия уже завершена");
        }

        List<GameEvent> events = new ArrayList<>();
        Instant now = Instant.now();

        switch (state.getPhase()) {
            case INITIAL_SETUP -> handleSetupMove(move, events, now);
            case ROLL_DICE -> handleRollDiceMove(move, events, now);
            case DISCARD_ON_SEVEN -> handleDiscardCardsMove(move, events, now);
            case MOVE_ROBBER -> handleMoveRobberMove(move, events, now);
            case MAIN_ACTIONS -> handleMainActionMove(move, events, now);
            case FINISHED -> throw new InvalidMoveException("Партия уже завершена");
        }

        state.recordMove(move);
        return events;
    }

    private void handleMainActionMove(Move move, List<GameEvent> events, Instant now) {
        Player currentPlayer = state.getCurrentPlayer();
        if (move.playerId() != currentPlayer.getId()) {
            throw new InvalidMoveException("Сейчас ходит игрок #" + currentPlayer.getId()
                    + ", а не #" + move.playerId());
        }

        switch (move) {
            case Move.BuildRoad buildRoad -> handleBuildRoad(currentPlayer, buildRoad.edgeId(), events, now);
            case Move.BuildSettlement buildSettlement ->
                    handleBuildSettlement(currentPlayer, buildSettlement.vertexId(), events, now);
            case Move.BuildCity buildCity -> handleBuildCity(currentPlayer, buildCity.vertexId(), events, now);
            case Move.TradeWithBankOrPort trade ->
                    handleTrade(currentPlayer, trade.giveResource(), trade.receiveResource(), events, now);
            case Move.EndTurn ignored -> handleEndTurn(currentPlayer, events, now);
            default -> throw new InvalidMoveException(
                    "Ход " + move.getClass().getSimpleName() + " недопустим в фазе MAIN_ACTIONS");
        }
    }

    private void handleBuildRoad(Player player, int edgeId, List<GameEvent> events, Instant now) {
        Board board = state.getBoard();
        Edge edge = board.getEdge(edgeId);

        if (edge.isOccupied()) {
            throw new InvalidMoveException("Ребро #" + edgeId + " уже занято");
        }
        if (!hasConnectingRoadOrBuilding(board, player.getId(), edge)) {
            throw new InvalidMoveException("Дорога #" + edgeId
                    + " должна примыкать к вашей дороге или постройке без прохода через чужое поселение/город");
        }

        Map<Resource, Integer> cost = BuildingType.ROAD.getCost();
        if (!player.canAfford(cost)) {
            throw new InvalidMoveException("Недостаточно ресурсов для постройки дороги");
        }

        player.payCost(cost);
        depositCostToBank(cost);
        edge.buildRoad(player.getId());

        events.add(new GameEvent.BuildingConstructed(player.getId(), BuildingType.ROAD, edgeId, now));
    }

    private void handleBuildSettlement(Player player, int vertexId, List<GameEvent> events, Instant now) {
        Board board = state.getBoard();
        Vertex vertex = board.getVertex(vertexId);

        if (vertex.isOccupied()) {
            throw new InvalidMoveException("Узел #" + vertexId + " уже занят");
        }
        if (!isDistanceRuleSatisfied(board, vertexId)) {
            throw new InvalidMoveException("Нарушено правило дистанции: соседний узел уже занят");
        }
        if (!hasOwnedRoadIncidentToVertex(board, player.getId(), vertexId)) {
            throw new InvalidMoveException("Для постройки поселения на узле #" + vertexId
                    + " требуется примыкающая дорога игрока #" + player.getId());
        }

        Map<Resource, Integer> cost = BuildingType.SETTLEMENT.getCost();
        if (!player.canAfford(cost)) {
            throw new InvalidMoveException("Недостаточно ресурсов для постройки поселения");
        }

        player.payCost(cost);
        depositCostToBank(cost);
        vertex.placeBuilding(player.getId(), BuildingType.SETTLEMENT);

        events.add(new GameEvent.BuildingConstructed(player.getId(), BuildingType.SETTLEMENT, vertexId, now));
        checkVictory(player, events, now);
    }

    private void handleBuildCity(Player player, int vertexId, List<GameEvent> events, Instant now) {
        Board board = state.getBoard();
        Vertex vertex = board.getVertex(vertexId);

        if (!Integer.valueOf(player.getId()).equals(vertex.getOwnerPlayerId())
                || vertex.getBuilding() != BuildingType.SETTLEMENT) {
            throw new InvalidMoveException("Улучшить до города можно только собственное поселение на узле #" + vertexId);
        }

        Map<Resource, Integer> cost = BuildingType.CITY.getCost();
        if (!player.canAfford(cost)) {
            throw new InvalidMoveException("Недостаточно ресурсов для постройки города");
        }

        player.payCost(cost);
        depositCostToBank(cost);
        vertex.placeBuilding(player.getId(), BuildingType.CITY);

        events.add(new GameEvent.BuildingConstructed(player.getId(), BuildingType.CITY, vertexId, now));
        checkVictory(player, events, now);
    }

    private void handleTrade(Player player, Resource giveResource, Resource receiveResource,
                             List<GameEvent> events, Instant now) {
        Objects.requireNonNull(giveResource, "Отдаваемый ресурс не может быть null");
        Objects.requireNonNull(receiveResource, "Получаемый ресурс не может быть null");

        if (giveResource == receiveResource) {
            throw new InvalidMoveException("Нельзя обменять ресурс сам на себя: " + giveResource.getTitle());
        }

        int rate = getBestTradeRate(player.getId(), giveResource);
        PortType usedPort = findBestPortForResource(player.getId(), giveResource);

        if (player.getResourceCount(giveResource) < rate) {
            throw new InvalidMoveException("Недостаточно карт ресурса " + giveResource.getTitle()
                    + " для обмена по курсу " + rate + ":1");
        }
        if (state.getBank().getCount(receiveResource) < 1) {
            throw new InvalidMoveException("В банке закончились карты ресурса " + receiveResource.getTitle());
        }

        player.removeResource(giveResource, rate);
        state.getBank().deposit(giveResource, rate);

        int received = state.getBank().draw(receiveResource, 1);
        player.addResource(receiveResource, received);

        events.add(new GameEvent.TradeCompleted(
                player.getId(), giveResource, rate, receiveResource, received, usedPort, now));
    }

    private void handleEndTurn(Player currentPlayer, List<GameEvent> events, Instant now) {
        int nextIndex = (state.getCurrentPlayerIndex() + 1) % state.getPlayers().size();
        state.setCurrentPlayerIndex(nextIndex);
        state.setPhase(GameState.Phase.ROLL_DICE);
        Player nextPlayer = state.getCurrentPlayer();
        events.add(new GameEvent.TurnEnded(currentPlayer.getId(), nextPlayer.getId(), now));
    }

    private void checkVictory(Player player, List<GameEvent> events, Instant now) {
        int points = calculateVictoryPoints(player.getId());
        if (points >= state.getVictoryPointsToWin()) {
            state.setWinnerPlayerId(player.getId());
            state.setPhase(GameState.Phase.FINISHED);
            events.add(new GameEvent.GameWon(player.getId(), points, now));
        }
    }

    private void depositCostToBank(Map<Resource, Integer> cost) {
        for (Map.Entry<Resource, Integer> entry : cost.entrySet()) {
            if (entry.getValue() > 0) {
                state.getBank().deposit(entry.getKey(), entry.getValue());
            }
        }
    }

    private List<PortType> getPlayerPorts(int playerId) {
        List<PortType> ports = new ArrayList<>();
        for (Vertex vertex : state.getBoard().getVertices().values()) {
            if (vertex.getPort() != null
                    && vertex.isOccupied()
                    && Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId())) {
                ports.add(vertex.getPort());
            }
        }
        return ports;
    }

    private boolean hasConnectingRoadOrBuilding(Board board, int playerId, Edge targetEdge) {
        int[] endpoints = {targetEdge.getVertexA(), targetEdge.getVertexB()};
        for (int vertexId : endpoints) {
            Vertex vertex = board.getVertex(vertexId);
            boolean hasOwnBuilding = vertex.isOccupied() && Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId());
            boolean blockedByOpponentBuilding = vertex.isOccupied()
                    && !Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId());

            if (hasOwnBuilding) {
                return true;
            }
            if (blockedByOpponentBuilding) {
                continue;
            }
            for (int incidentEdgeId : board.getIncidentEdgeIds(vertexId)) {
                if (incidentEdgeId == targetEdge.getId()) {
                    continue;
                }
                Edge incidentEdge = board.getEdge(incidentEdgeId);
                if (Integer.valueOf(playerId).equals(incidentEdge.getOwnerPlayerId())) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasOwnedRoadIncidentToVertex(Board board, int playerId, int vertexId) {
        for (int edgeId : board.getIncidentEdgeIds(vertexId)) {
            Edge edge = board.getEdge(edgeId);
            if (Integer.valueOf(playerId).equals(edge.getOwnerPlayerId())) {
                return true;
            }
        }
        return false;
    }

    private void handleSetupMove(Move move, List<GameEvent> events, Instant now) {
        if (!(move instanceof Move.SetupSettlementAndRoad setupMove)) {
            throw new InvalidMoveException("На этапе начальной расстановки ожидается ход SetupSettlementAndRoad");
        }

        int expectedPlayerId = setupOrder.get(setupStepIndex);
        if (setupMove.playerId() != expectedPlayerId) {
            throw new InvalidMoveException("Сейчас ходит игрок #" + expectedPlayerId
                    + ", а не #" + setupMove.playerId());
        }

        Board board = state.getBoard();
        Vertex vertex = board.getVertex(setupMove.vertexId());
        Edge edge = board.getEdge(setupMove.edgeId());

        if (vertex.isOccupied()) {
            throw new InvalidMoveException("Узел #" + vertex.getId() + " уже занят");
        }
        if (!isDistanceRuleSatisfied(board, vertex.getId())) {
            throw new InvalidMoveException("Нарушено правило дистанции: соседний узел уже занят");
        }
        if (edge.isOccupied()) {
            throw new InvalidMoveException("Ребро #" + edge.getId() + " уже занято");
        }
        if (!edge.connects(vertex.getId())) {
            throw new InvalidMoveException("Дорога #" + edge.getId()
                    + " должна примыкать к устанавливаемому поселению #" + vertex.getId());
        }

        vertex.placeBuilding(expectedPlayerId, BuildingType.SETTLEMENT);
        edge.buildRoad(expectedPlayerId);
        setupSettlementsPlaced++;

        events.add(new GameEvent.BuildingConstructed(expectedPlayerId, BuildingType.SETTLEMENT, vertex.getId(), now));
        events.add(new GameEvent.BuildingConstructed(expectedPlayerId, BuildingType.ROAD, edge.getId(), now));

        if (setupSettlementsPlaced > state.getPlayers().size()) {
            Player player = state.getPlayerById(expectedPlayerId);
            grantStartingResources(player, vertex.getId(), events, now);
        }

        setupStepIndex++;
        if (setupStepIndex >= setupOrder.size()) {
            state.setCurrentPlayerIndex(0);
            state.setPhase(GameState.Phase.ROLL_DICE);
        } else {
            state.setCurrentPlayerIndex(playerIndexById(setupOrder.get(setupStepIndex)));
        }
    }

    private void handleRollDiceMove(Move move, List<GameEvent> events, Instant now) {
        if (!(move instanceof Move.RollDice rollMove)) {
            throw new InvalidMoveException("В фазе броска кубиков ожидается ход RollDice");
        }
        Player currentPlayer = state.getCurrentPlayer();
        if (rollMove.playerId() != currentPlayer.getId()) {
            throw new InvalidMoveException("Сейчас бросает кубики игрок #" + currentPlayer.getId());
        }

        int die1 = 1 + random.nextInt(6);
        int die2 = 1 + random.nextInt(6);
        int total = die1 + die2;
        events.add(new GameEvent.DiceRolled(currentPlayer.getId(), die1, die2, total, now));

        if (total == 7) {
            pendingDiscardPlayerIds.clear();
            for (Player player : state.getPlayers()) {
                if (player.getTotalCards() > 7) {
                    pendingDiscardPlayerIds.add(player.getId());
                }
            }
            if (!pendingDiscardPlayerIds.isEmpty()) {
                state.setPhase(GameState.Phase.DISCARD_ON_SEVEN);
            } else {
                state.setPhase(GameState.Phase.MOVE_ROBBER);
            }
            return;
        }

        distributeResourcesForRoll(total, events, now);
        state.setPhase(GameState.Phase.MAIN_ACTIONS);
    }

    private void handleDiscardCardsMove(Move move, List<GameEvent> events, Instant now) {
        if (!(move instanceof Move.DiscardCards discardMove)) {
            throw new InvalidMoveException("При выпадении 7 ожидается ход DiscardCards");
        }
        int playerId = discardMove.playerId();
        if (!pendingDiscardPlayerIds.contains(playerId)) {
            throw new InvalidMoveException("Игрок #" + playerId + " не должен сбрасывать карты или уже сбросил их");
        }

        Player player = state.getPlayerById(playerId);
        int expectedToDiscard = player.getTotalCards() / 2;

        Map<Resource, Integer> cardsToDiscard = Objects.requireNonNull(
                discardMove.cardsToDiscard(), "Карта сбрасываемых ресурсов не может быть null");

        int actualDiscardCount = 0;
        for (Map.Entry<Resource, Integer> entry : cardsToDiscard.entrySet()) {
            int count = entry.getValue();
            if (count < 0) {
                throw new InvalidMoveException("Количество сбрасываемых карт не может быть отрицательным");
            }
            actualDiscardCount += count;
        }

        if (actualDiscardCount != expectedToDiscard) {
            throw new InvalidMoveException("Игрок #" + playerId + " должен сбросить ровно "
                    + expectedToDiscard + " карт, а указано: " + actualDiscardCount);
        }
        if (!player.canAfford(cardsToDiscard)) {
            throw new InvalidMoveException("У игрока #" + playerId + " недостаточно выбранных карт для сброса");
        }

        EnumMap<Resource, Integer> discardedSummary = new EnumMap<>(Resource.class);
        for (Map.Entry<Resource, Integer> entry : cardsToDiscard.entrySet()) {
            Resource res = entry.getKey();
            int count = entry.getValue();
            if (count > 0) {
                player.removeResource(res, count);
                state.getBank().deposit(res, count);
                discardedSummary.put(res, count);
            }
        }

        events.add(new GameEvent.CardsDiscarded(playerId, discardedSummary, now));
        pendingDiscardPlayerIds.remove(playerId);

        if (pendingDiscardPlayerIds.isEmpty()) {
            state.setPhase(GameState.Phase.MOVE_ROBBER);
        }
    }

    private void handleMoveRobberMove(Move move, List<GameEvent> events, Instant now) {
        if (!(move instanceof Move.MoveRobber robberMove)) {
            throw new InvalidMoveException("Ожидается ход перемещения разбойника MoveRobber");
        }
        Player actor = state.getCurrentPlayer();
        if (robberMove.playerId() != actor.getId()) {
            throw new InvalidMoveException("Перемещать разбойника может только активный игрок #" + actor.getId());
        }

        Board board = state.getBoard();
        int targetHexId = robberMove.targetHexId();
        board.getHex(targetHexId);

        if (targetHexId == board.getRobberHexId()) {
            throw new InvalidMoveException("Разбойник должен быть перемещён на другой гекс (сейчас он на #" + targetHexId + ")");
        }

        board.setRobberHexId(targetHexId);

        Integer victimId = robberMove.victimPlayerId();
        Resource stolenResource = null;
        Integer actualVictimId = null;

        if (victimId != null) {
            if (victimId == actor.getId()) {
                throw new InvalidMoveException("Нельзя ограбить самого себя");
            }
            if (!hasBuildingOnHex(board, targetHexId, victimId)) {
                throw new InvalidMoveException("У игрока #" + victimId + " нет построек на гексе #" + targetHexId);
            }
            Player victim = state.getPlayerById(victimId);
            stolenResource = stealRandomCard(victim, actor);
            if (stolenResource != null) {
                actualVictimId = victimId;
            }
        }

        events.add(new GameEvent.RobberMoved(actor.getId(), targetHexId, actualVictimId, stolenResource, now));
        state.setPhase(GameState.Phase.MAIN_ACTIONS);
    }

    private void distributeResourcesForRoll(int diceSum, List<GameEvent> events, Instant now) {
        Board board = state.getBoard();
        Bank bank = state.getBank();

        for (Hex hex : board.getHexes().values()) {
            if (hex.isDesert() || hex.getNumberToken() != diceSum || hex.getId() == board.getRobberHexId()) {
                continue;
            }
            Resource resource = hex.getResource();
            for (int vertexId : hex.getVertexIds()) {
                Vertex vertex = board.getVertex(vertexId);
                if (vertex.isOccupied() && vertex.getOwnerPlayerId() != null) {
                    int income = vertex.getBuilding() == BuildingType.CITY ? 2 : 1;
                    int granted = bank.draw(resource, income);
                    if (granted > 0) {
                        Player owner = state.getPlayerById(vertex.getOwnerPlayerId());
                        owner.addResource(resource, granted);
                        events.add(new GameEvent.ResourceDistributed(owner.getId(), resource, granted, now));
                    }
                }
            }
        }
    }

    private void grantStartingResources(Player player, int settlementVertexId, List<GameEvent> events, Instant now) {
        Board board = state.getBoard();
        Bank bank = state.getBank();
        for (Hex hex : board.getHexes().values()) {
            if (!hex.isDesert() && hex.getVertexIds().contains(settlementVertexId)) {
                Resource res = hex.getResource();
                int granted = bank.draw(res, 1);
                if (granted > 0) {
                    player.addResource(res, granted);
                    events.add(new GameEvent.ResourceDistributed(player.getId(), res, granted, now));
                }
            }
        }
    }

    private boolean isDistanceRuleSatisfied(Board board, int vertexId) {
        for (int neighborId : board.getAdjacentVertexIds(vertexId)) {
            if (board.getVertex(neighborId).isOccupied()) {
                return false;
            }
        }
        return true;
    }

    private boolean hasBuildingOnHex(Board board, int hexId, int playerId) {
        Hex hex = board.getHex(hexId);
        for (int vertexId : hex.getVertexIds()) {
            Vertex vertex = board.getVertex(vertexId);
            if (vertex.isOccupied() && Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId())) {
                return true;
            }
        }
        return false;
    }

    private Resource stealRandomCard(Player victim, Player thief) {
        List<Resource> available = new ArrayList<>();
        for (Map.Entry<Resource, Integer> entry : victim.getHand().entrySet()) {
            for (int i = 0; i < entry.getValue(); i++) {
                available.add(entry.getKey());
            }
        }
        if (available.isEmpty()) {
            return null;
        }
        Resource chosen = available.get(random.nextInt(available.size()));
        victim.removeResource(chosen, 1);
        thief.addResource(chosen, 1);
        return chosen;
    }

    private List<Integer> buildSnakeSetupOrder(int playerCount) {
        List<Integer> order = new ArrayList<>(playerCount * 2);
        for (int id = 1; id <= playerCount; id++) {
            order.add(id);
        }
        for (int id = playerCount; id >= 1; id--) {
            order.add(id);
        }
        return order;
    }

    private int playerIndexById(int playerId) {
        List<Player> players = state.getPlayers();
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).getId() == playerId) {
                return i;
            }
        }
        throw new IllegalArgumentException("Игрок не найден: #" + playerId);
    }
}