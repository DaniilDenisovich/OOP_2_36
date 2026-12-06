package colonists.cli;

import colonists.engine.GameEngine;
import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.event.GameEvent;
import colonists.exception.InvalidMoveException;
import colonists.model.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/**
 * Консольное приложение для запуска партии и вывода журнала событий.
 */
public class Main {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        System.out.println("=== КОЛОНИЗАТОРЫ: ОСТРОВ, РЕСУРСЫ, ОБМЕН ===");
        System.out.println("Выберите режим:");
        System.out.println("1 - Автопрогон ботами (по seed)");
        System.out.println("2 - Игра за консолью (Игрок #1 человек, остальные боты)");
        System.out.print("> ");

        String choice = scanner.hasNextLine() ? scanner.nextLine().trim() : "1";
        long seed = 42L;
        boolean humanFirstPlayer = "2".equals(choice);

        if (!humanFirstPlayer) {
            System.out.print("Введите seed (по умолчанию 42): ");
            if (scanner.hasNextLine()) {
                String seedInput = scanner.nextLine().trim();
                if (!seedInput.isEmpty()) {
                    seed = Long.parseLong(seedInput);
                }
            }
        }

        List<String> names = List.of("Игрок-1", "Игрок-2", "Игрок-3");
        GameEngine engine = new GameEngine(seed, names);

        Map<Integer, GameController> controllers = new HashMap<>();
        GameController botController = new SimpleBotController();
        for (Player player : engine.getState().getPlayers()) {
            if (humanFirstPlayer && player.getId() == 1) {
                controllers.put(player.getId(), new ConsolePlayerController(scanner));
            } else {
                controllers.put(player.getId(), botController);
            }
        }

        printEvent(engine.startGameEvent());

        while (engine.getState().getPhase() != GameState.Phase.FINISHED) {
            GameState state = engine.getState();
            Player currentPlayer = state.getCurrentPlayer();
            GameController controller = controllers.get(currentPlayer.getId());

            try {
                Move move = controller.chooseMove(state, currentPlayer);
                List<GameEvent> events = engine.applyMove(move);
                for (GameEvent event : events) {
                    printEvent(event);
                }
            } catch (InvalidMoveException | IllegalArgumentException ex) {
                System.out.println("Ошибка хода: " + ex.getMessage());
                if (!humanFirstPlayer) {
                    break;
                }
            }
        }

        printFinalScores(engine);
    }

    private static void printEvent(GameEvent event) {
        System.out.println("[ЖУРНАЛ] " + event.description());
    }

    private static void printFinalScores(GameEngine engine) {
        System.out.println("\n=== ИТОГИ ПАРТИИ ===");
        for (Player player : engine.getState().getPlayers()) {
            int vp = engine.calculateVictoryPoints(player.getId());
            System.out.println("Игрок #" + player.getId() + " (" + player.getName() + "): "
                    + vp + " очков | карт в руке: " + player.getTotalCards());
        }
        Integer winnerId = engine.getState().getWinnerPlayerId();
        String winnerLabel = (winnerId != null)
                ? "игрок #" + winnerId
                : "не определён";
        System.out.println("Победитель: " + winnerLabel
                + " | Всего ходов: " + engine.getState().getMoveHistory().size());
    }
}