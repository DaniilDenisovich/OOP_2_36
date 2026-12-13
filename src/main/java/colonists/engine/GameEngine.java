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
 * Игровой движок (конечный автомат правил игры «Колонизаторы»).
 * Валидирует ходы, обновляет состояние и возвращает список игровых событий без обращения к консоли.
 */
public class GameEngine {

    public static final int DEFAULT_VICTORY_POINTS = 5;
    public static final int BANK_TRADE_RATE = 4;
    public static final int MIN_LONGEST_ROAD_LENGTH = 5;
    public static final int LONGEST_ROAD_BONUS_POINTS = 2;

    private final Random random;
    private final GameState state;

    private final List<Integer> setupOrder;
    private int setupStepIndex;
    private int setupSettlementsPlaced;

    private final Set<Integer> pendingDiscardPlayerIds = new LinkedHashSet<>();

    public GameEngine(long seed, List<String> playerNames) {
        this(seed, playerNames, DEFAULT_VICTORY_POINTS);
    }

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

    public GameState getState() {
        return state;
    }

    public int getExpectedActorId() {
        if (state.getPhase() == GameState.Phase.DISCARD_ON_SEVEN && !pendingDiscardPlayerIds.isEmpty()) {
            return pendingDiscardPlayerIds.iterator().next();
        }
        return state.getCurrentPlayer().getId();
    }

    public GameEvent startGameEvent() {
        return new GameEvent.GameStarted(state.getPlayers().size(), state.getSeed(), Instant.now());
    }

    public int calculateVictoryPoints(int playerId) {
        state.getPlayerById(playerId);
        int points = 0;
        for (Vertex vertex : state.getBoard().getVertices().values()) {
            if (Integer.valueOf(playerId).equals(vertex.getOwnerPlayerId()) && vertex.getBuilding() != null) {
                points += vertex.getBuilding().getVictoryPoints();
            }
        }
        if (Integer.valueOf(playerId).equals(state.getLongestRoadPlayerId())) {
            points += LONGEST_ROAD_BONUS_POINTS;
        }
        return points;
    }

    public int getBestTradeRate(int playerId, Resource giveResource) {
        state.getPlayerById(playerId);
        return state.getBoard().getBestTradeRate(playerId, giveResource, BANK_TRADE_RATE);
    }

    public PortType findBestPortForResource(int playerId, Resource giveResource) {
        state.getPlayerById(playerId);
        return state.getBoard().findBestPort(playerId, giveResource);
    }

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
        Player currentPlayer = requireCurrentPlayer(move);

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
        if (!board.canConnectRoad(player.getId(), edgeId)) {
            throw new InvalidMoveException("Дорога #" + edgeId
                    + " должна примыкать к вашей дороге или постройке без прохода через чужое поселение/город");
        }

        payForBuilding(player, BuildingType.ROAD);
        edge.buildRoad(player.getId());
        events.add(new GameEvent.BuildingConstructed(player.getId(), BuildingType.ROAD, edgeId, now));

        updateLongestRoad(events, now);
        checkVictory(player, events, now);
    }

    private void handleBuildSettlement(Player player, int vertexId, List<GameEvent> events, Instant now) {
        Board board = state.getBoard();
        Vertex vertex = board.getVertex(vertexId);

        if (vertex.isOccupied()) {
            throw new InvalidMoveException("Узел #" + vertexId + " уже занят");
        }
        if (!board.isDistanceRuleSatisfied(vertexId)) {
            throw new InvalidMoveException("Нарушено правило дистанции: соседний узел уже занят");
        }
        if (!board.hasOwnedRoadAtVertex(player.getId(), vertexId)) {
            throw new InvalidMoveException("Для постройки поселения на узле #" + vertexId
                    + " требуется примыкающая дорога игрока #" + player.getId());
        }

        payForBuilding(player, BuildingType.SETTLEMENT);
        vertex.placeBuilding(player.getId(), BuildingType.SETTLEMENT);

        events.add(new GameEvent.BuildingConstructed(player.getId(), BuildingType.SETTLEMENT, vertexId, now));
        updateLongestRoad(events, now);
        checkVictory(player, events, now);
    }

    private void handleBuildCity(Player player, int vertexId, List<GameEvent> events, Instant now) {
        Vertex vertex = state.getBoard().getVertex(vertexId);

        if (!Integer.valueOf(player.getId()).equals(vertex.getOwnerPlayerId())
                || vertex.getBuilding() != BuildingType.SETTLEMENT) {
            throw new InvalidMoveException("Улучшить до города можно только собственное поселение на узле #" + vertexId);
        }

        payForBuilding(player, BuildingType.CITY);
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

        PortType usedPort = state.getBoard().findBestPort(player.getId(), giveResource);
        int rate = (usedPort != null && usedPort.getRate() < BANK_TRADE_RATE)
                ? usedPort.getRate()
                : BANK_TRADE_RATE;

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
        if (!board.isDistanceRuleSatisfied(vertex.getId())) {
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
            grantStartingResources(state.getPlayerById(expectedPlayerId), vertex.getId(), events, now);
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
        if (!(move instanceof Move.RollDice)) {
            throw new InvalidMoveException("В фазе броска кубиков ожидается ход RollDice");
        }
        Player currentPlayer = requireCurrentPlayer(move);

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
            state.setPhase(pendingDiscardPlayerIds.isEmpty()
                    ? GameState.Phase.MOVE_ROBBER
                    : GameState.Phase.DISCARD_ON_SEVEN);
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
        for (int count : cardsToDiscard.values()) {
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
            if (entry.getValue() > 0) {
                player.removeResource(entry.getKey(), entry.getValue());
                state.getBank().deposit(entry.getKey(), entry.getValue());
                discardedSummary.put(entry.getKey(), entry.getValue());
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
        Player actor = requireCurrentPlayer(move);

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
            if (!board.hasBuildingOnHex(targetHexId, victimId)) {
                throw new InvalidMoveException("У игрока #" + victimId + " нет построек на гексе #" + targetHexId);
            }
            stolenResource = stealRandomCard(state.getPlayerById(victimId), actor);
            if (stolenResource != null) {
                actualVictimId = victimId;
            }
        }

        events.add(new GameEvent.RobberMoved(actor.getId(), targetHexId, actualVictimId, stolenResource, now));
        state.setPhase(GameState.Phase.MAIN_ACTIONS);
    }

    private void updateLongestRoad(List<GameEvent> events, Instant now) {
        Board board = state.getBoard();
        Integer previousOwnerId = state.getLongestRoadPlayerId();
        int threshold = MIN_LONGEST_ROAD_LENGTH - 1;
        Integer candidateLeaderId = null;
        int candidateLeaderLength = 0;

        if (previousOwnerId != null) {
            int previousOwnerLen = board.calculateLongestRoadLength(previousOwnerId);
            if (previousOwnerLen >= MIN_LONGEST_ROAD_LENGTH) {
                candidateLeaderId = previousOwnerId;
                candidateLeaderLength = previousOwnerLen;
                threshold = previousOwnerLen;
            }
        }

        boolean tieForNewLeader = false;
        for (Player p : state.getPlayers()) {
            if (Objects.equals(p.getId(), candidateLeaderId)) {
                continue;
            }
            int len = board.calculateLongestRoadLength(p.getId());
            if (len > threshold) {
                if (candidateLeaderId == null || !Objects.equals(previousOwnerId, candidateLeaderId)) {
                    if (len == candidateLeaderLength) {
                        tieForNewLeader = true;
                    } else if (len > candidateLeaderLength) {
                        candidateLeaderId = p.getId();
                        candidateLeaderLength = len;
                        tieForNewLeader = false;
                    }
                } else {
                    candidateLeaderId = p.getId();
                    candidateLeaderLength = len;
                    threshold = len;
                    tieForNewLeader = false;
                }
            }
        }

        Integer newOwnerId = tieForNewLeader ? null : candidateLeaderId;
        if (!Objects.equals(previousOwnerId, newOwnerId)) {
            state.setLongestRoadPlayerId(newOwnerId);
            int reportedLength = (newOwnerId != null) ? candidateLeaderLength : 0;
            events.add(new GameEvent.LongestRoadChanged(previousOwnerId, newOwnerId, reportedLength, now));
        }
    }

    private Player requireCurrentPlayer(Move move) {
        Player currentPlayer = state.getCurrentPlayer();
        if (move.playerId() != currentPlayer.getId()) {
            throw new InvalidMoveException("Сейчас ходит игрок #" + currentPlayer.getId()
                    + ", а не #" + move.playerId());
        }
        return currentPlayer;
    }

    private void payForBuilding(Player player, BuildingType buildingType) {
        Map<Resource, Integer> cost = buildingType.getCost();
        if (!player.canAfford(cost)) {
            throw new InvalidMoveException("Недостаточно ресурсов для постройки «" + buildingType.getTitle() + "»");
        }
        player.payCost(cost);
        for (Map.Entry<Resource, Integer> entry : cost.entrySet()) {
            if (entry.getValue() > 0) {
                state.getBank().deposit(entry.getKey(), entry.getValue());
            }
        }
    }

    private void checkVictory(Player player, List<GameEvent> events, Instant now) {
        int points = calculateVictoryPoints(player.getId());
        if (points >= state.getVictoryPointsToWin()) {
            state.setWinnerPlayerId(player.getId());
            state.setPhase(GameState.Phase.FINISHED);
            events.add(new GameEvent.GameWon(player.getId(), points, now));
        }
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