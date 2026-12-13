package colonists.cli;

import colonists.bot.BotStrategy;
import colonists.bot.GreedyScoreStrategy;
import colonists.bot.ScarceResourceStrategy;
import colonists.engine.GameEngine;
import colonists.engine.GameReplayService;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.event.GameEvent;
import colonists.exception.InvalidMoveException;
import colonists.io.GameStorage;
import colonists.model.Player;
import colonists.tournament.MatchResult;
import colonists.tournament.TournamentReport;
import colonists.tournament.TournamentRunner;
import colonists.tournament.TournamentStatistics;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/**
 * Консольная точка входа приложения «Колонизаторы: остров, ресурсы, обмен».
 * Поддерживает одиночную партию ботов с JSON-снимком и реплеем, игру с человеком
 * и многопоточный турнир на 100 партий со статистикой на Stream API.
 */
public class Main {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        System.out.println("=== КОЛОНИЗАТОРЫ: ОСТРОВ, РЕСУРСЫ, ОБМЕН ===");
        System.out.println("Выберите режим:");
        System.out.println("1 - Партия умных ботов + сохранение в JSON и повтор из журнала (Replay)");
        System.out.println("2 - Игра за консолью (Игрок #1 человек против умных ботов)");
        System.out.println("3 - Турнир из 100 партий (параллельный запуск + статистика Stream API)");
        System.out.print("> ");

        String choice = scanner.hasNextLine() ? scanner.nextLine().trim() : "1";
        long seed = readSeed(scanner);

        switch (choice) {
            case "2" -> runSingleMatch(scanner, seed, true);
            case "3" -> runTournamentMode(seed);
            default -> runSingleMatch(scanner, seed, false);
        }
    }

    private static long readSeed(Scanner scanner) {
        System.out.print("Введите seed (по умолчанию 42): ");
        if (scanner.hasNextLine()) {
            String seedInput = scanner.nextLine().trim();
            if (!seedInput.isEmpty()) {
                return Long.parseLong(seedInput);
            }
        }
        return 42L;
    }

    private static void runSingleMatch(Scanner scanner, long seed, boolean humanFirstPlayer) {
        BotStrategy greedy = new GreedyScoreStrategy();
        BotStrategy scarce = new ScarceResourceStrategy();

        List<String> names = humanFirstPlayer
                ? List.of("Человек", greedy.getStrategyName(), scarce.getStrategyName())
                : List.of(greedy.getStrategyName(), scarce.getStrategyName(), "Базовый бот");

        GameEngine engine = new GameEngine(seed, names, 10);

        Map<Integer, GameController> controllers = new HashMap<>();
        if (humanFirstPlayer) {
            controllers.put(1, new ConsolePlayerController(scanner));
            controllers.put(2, greedy);
            controllers.put(3, scarce);
        } else {
            controllers.put(1, greedy);
            controllers.put(2, scarce);
            controllers.put(3, new SimpleBotController());
        }

        printEvent(engine.startGameEvent());

        int safetyLimit = 2500;
        int steps = 0;
        while (engine.getState().getPhase() != GameState.Phase.FINISHED && steps < safetyLimit) {
            GameState state = engine.getState();
            Player actor = state.getPlayerById(engine.getExpectedActorId());
            GameController controller = controllers.get(actor.getId());

            try {
                Move move = controller.chooseMove(state, actor);
                List<GameEvent> events = engine.applyMove(move);
                for (GameEvent event : events) {
                    printEvent(event);
                }
                steps++;
            } catch (InvalidMoveException | IllegalArgumentException ex) {
                System.out.println("Ошибка хода: " + ex.getMessage());
                if (!humanFirstPlayer) {
                    break;
                }
            }
        }

        printFinalScores(engine);

        if (!humanFirstPlayer) {
            verifyJsonAndReplay(engine.getState());
        }
    }

    private static void verifyJsonAndReplay(GameState finishedState) {
        GameStorage storage = new GameStorage();
        String json = storage.toJson(finishedState);
        GameState restoredFromJson = storage.fromJson(json);

        GameReplayService replayService = new GameReplayService();
        GameEngine replayedEngine = replayService.replay(restoredFromJson);

        boolean jsonMatches = replayService.statesMatch(finishedState, restoredFromJson);
        boolean replayMatches = replayService.statesMatch(finishedState, replayedEngine.getState());

        System.out.println("\n=== ПРОВЕРКА JSON И РЕПЛЕЯ ===");
        System.out.println("Размер JSON-снимка: " + json.length() + " символов");
        System.out.println("Совпадение после загрузки из JSON: " + jsonMatches);
        System.out.println("Совпадение после повтора по журналу ходов: " + replayMatches);
    }

    private static void runTournamentMode(long baseSeed) {
        List<BotStrategy> participants = List.of(
                new GreedyScoreStrategy(),
                new ScarceResourceStrategy(),
                new GreedyScoreStrategy()
        );

        int gamesCount = TournamentRunner.DEFAULT_TOURNAMENT_GAMES;
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));

        TournamentRunner runner = new TournamentRunner(participants);

        long t1 = System.nanoTime();
        List<MatchResult> sequentialResults = runner.runSequential(baseSeed, gamesCount);
        long sequentialMs = (System.nanoTime() - t1) / 1_000_000L;

        long t2 = System.nanoTime();
        List<MatchResult> parallelResults = runner.runParallel(baseSeed, gamesCount, threads);
        long parallelMs = (System.nanoTime() - t2) / 1_000_000L;

        boolean identical = sequentialResults.equals(parallelResults);

        TournamentStatistics statistics = new TournamentStatistics();
        TournamentReport report = statistics.analyze(parallelResults);

        System.out.println(statistics.formatTable(report));
        System.out.println("Время 1 поток: " + sequentialMs + " мс | "
                + threads + " потока(ов): " + parallelMs + " мс | "
                + "Полное совпадение результатов: " + identical);
    }

    private static void printEvent(GameEvent event) {
        System.out.println("[ЖУРНАЛ] " + event.description());
    }

    private static void printFinalScores(GameEngine engine) {
        System.out.println("\n=== ИТОГИ ПАРТИИ ===");
        Integer longestRoadOwner = engine.getState().getLongestRoadPlayerId();
        for (Player player : engine.getState().getPlayers()) {
            int vp = engine.calculateVictoryPoints(player.getId());
            int roadLen = engine.getState().getBoard().calculateLongestRoadLength(player.getId());
            String roadTag = Integer.valueOf(player.getId()).equals(longestRoadOwner)
                    ? " [Самая длинная дорога +2]"
                    : "";
            System.out.println("Игрок #" + player.getId() + " (" + player.getName() + "): "
                    + vp + " очков | дорога: " + roadLen + roadTag
                    + " | карт в руке: " + player.getTotalCards());
        }
        Integer winnerId = engine.getState().getWinnerPlayerId();
        String winnerLabel = (winnerId != null)
                ? "игрок #" + winnerId
                : "не определён";
        System.out.println("Победитель: " + winnerLabel
                + " | Всего ходов: " + engine.getState().getMoveHistory().size());
    }
}