package colonists.tournament;

import colonists.bot.BotStrategy;
import colonists.engine.GameEngine;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Board;
import colonists.model.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Турнирный движок для автоматического прогона серии партий между стратегиями ботов
 * в однопоточном или многопоточном ({@link ExecutorService}) режиме.
 * Гарантирует детерминированность и полное совпадение результатов между режимами.
 */
public class TournamentRunner {

    public static final int DEFAULT_TOURNAMENT_GAMES = 100;
    public static final int DEFAULT_TOURNAMENT_VICTORY_POINTS = 10;
    public static final int DEFAULT_MAX_MOVES_PER_GAME = 2500;

    private final List<BotStrategy> strategies;
    private final int victoryPointsToWin;
    private final int maxMovesPerGame;

    /**
     * Создаёт турнирный движок с классическим порогом победы (10 очков)
     * и защитным лимитом 2500 ходов на партию.
     *
     * @param strategies список стратегий-участников (от 2 до 4)
     */
    public TournamentRunner(List<BotStrategy> strategies) {
        this(strategies, DEFAULT_TOURNAMENT_VICTORY_POINTS, DEFAULT_MAX_MOVES_PER_GAME);
    }

    /**
     * Создаёт турнирный движок с настраиваемым порогом победы и лимитом ходов.
     *
     * @param strategies         список стратегий-участников (от 2 до 4)
     * @param victoryPointsToWin целевое количество победных очков
     * @param maxMovesPerGame    максимальное число ходов в одной партии
     */
    public TournamentRunner(List<BotStrategy> strategies, int victoryPointsToWin, int maxMovesPerGame) {
        Objects.requireNonNull(strategies, "Список стратегий не может быть null");
        if (strategies.size() < 2 || strategies.size() > 4) {
            throw new IllegalArgumentException("В турнирной партии должно участвовать от 2 до 4 стратегий: "
                    + strategies.size());
        }
        if (victoryPointsToWin <= 0) {
            throw new IllegalArgumentException("Целевое число победных очков должно быть положительным");
        }
        if (maxMovesPerGame <= 0) {
            throw new IllegalArgumentException("Лимит ходов на партию должен быть положительным");
        }
        this.strategies = List.copyOf(strategies);
        this.victoryPointsToWin = victoryPointsToWin;
        this.maxMovesPerGame = maxMovesPerGame;
    }

    /**
     * Запускает турнир из {@code gamesCount} партий последовательно в одном потоке.
     *
     * @param baseSeed   базовое зерно генератора случайных чисел
     * @param gamesCount количество партий в турнире
     * @return упорядоченный список результатов всех партий
     */
    public List<MatchResult> runSequential(long baseSeed, int gamesCount) {
        validateGamesCount(gamesCount);
        List<MatchResult> results = new ArrayList<>(gamesCount);
        for (int matchIndex = 0; matchIndex < gamesCount; matchIndex++) {
            results.add(playSingleMatch(matchIndex, baseSeed + matchIndex));
        }
        return results;
    }

    /**
     * Запускает турнир из {@code gamesCount} партий параллельно в пуле из {@code threadCount} потоков.
     * Порядок результатов и исход каждой партии строго совпадают с {@link #runSequential(long, int)}.
     *
     * @param baseSeed    базовое зерно генератора случайных чисел
     * @param gamesCount  количество партий в турнире
     * @param threadCount количество рабочих потоков пула
     * @return упорядоченный список результатов всех партий
     */
    public List<MatchResult> runParallel(long baseSeed, int gamesCount, int threadCount) {
        validateGamesCount(gamesCount);
        if (threadCount <= 0) {
            throw new IllegalArgumentException("Количество потоков должно быть положительным: " + threadCount);
        }

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        try {
            List<Callable<MatchResult>> tasks = new ArrayList<>(gamesCount);
            for (int matchIndex = 0; matchIndex < gamesCount; matchIndex++) {
                final int idx = matchIndex;
                final long seed = baseSeed + matchIndex;
                tasks.add(() -> playSingleMatch(idx, seed));
            }

            List<Future<MatchResult>> futures = executor.invokeAll(tasks);
            List<MatchResult> results = new ArrayList<>(gamesCount);
            for (Future<MatchResult> future : futures) {
                results.add(future.get());
            }
            return results;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Выполнение турнира было прервано", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Ошибка при выполнении турнирной партии", e.getCause());
        } finally {
            executor.shutdown();
        }
    }

    /**
     * Проигрывает одну изолированную партию с заданным индексом и {@code seed}.
     * Стартовые места участников циклически сдвигаются в зависимости от {@code matchIndex}.
     *
     * @param matchIndex индекс партии
     * @param seed       зерно случайных чисел
     * @return результат сыгранной партии
     */
    public MatchResult playSingleMatch(int matchIndex, long seed) {
        int count = strategies.size();
        List<BotStrategy> seatedStrategies = new ArrayList<>(count);
        List<String> playerNames = new ArrayList<>(count);

        for (int seat = 0; seat < count; seat++) {
            BotStrategy strategy = strategies.get((matchIndex + seat) % count);
            seatedStrategies.add(strategy);
            playerNames.add(strategy.getStrategyName() + " [Место " + (seat + 1) + "]");
        }

        GameEngine engine = new GameEngine(seed, playerNames, victoryPointsToWin);
        Map<Integer, BotStrategy> strategyByPlayerId = new HashMap<>();
        for (int seat = 0; seat < count; seat++) {
            strategyByPlayerId.put(seat + 1, seatedStrategies.get(seat));
        }

        int steps = 0;
        while (engine.getState().getPhase() != GameState.Phase.FINISHED && steps < maxMovesPerGame) {
            GameState state = engine.getState();
            int actorId = engine.getExpectedActorId();
            Player actor = state.getPlayerById(actorId);
            BotStrategy strategy = strategyByPlayerId.get(actorId);

            Move move = strategy.chooseMove(state, actor);
            engine.applyMove(move);
            steps++;
        }

        GameState finalState = engine.getState();
        Board finalBoard = finalState.getBoard();
        Integer winnerId = finalState.getWinnerPlayerId();
        boolean finished = finalState.getPhase() == GameState.Phase.FINISHED && winnerId != null;

        String winnerStrategyName = null;
        List<MatchParticipantResult> participantResults = new ArrayList<>(count);

        for (Player player : finalState.getPlayers()) {
            int pId = player.getId();
            BotStrategy strategy = strategyByPlayerId.get(pId);
            boolean isWinner = Objects.equals(winnerId, pId);
            if (isWinner) {
                winnerStrategyName = strategy.getStrategyName();
            }

            participantResults.add(new MatchParticipantResult(
                    pId,
                    player.getName(),
                    strategy.getStrategyName(),
                    engine.calculateVictoryPoints(pId),
                    isWinner,
                    finalBoard.calculateLongestRoadLength(pId),
                    player.getTotalCards()
            ));
        }

        return new MatchResult(
                matchIndex,
                seed,
                finished,
                winnerStrategyName,
                winnerId,
                finalState.getMoveHistory().size(),
                participantResults
        );
    }

    private void validateGamesCount(int gamesCount) {
        if (gamesCount <= 0) {
            throw new IllegalArgumentException("Количество партий в турнире должно быть положительным: " + gamesCount);
        }
    }
}