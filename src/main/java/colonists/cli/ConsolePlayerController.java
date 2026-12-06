package colonists.cli;

import colonists.engine.GameState;
import colonists.engine.Move;
import colonists.model.Player;
import colonists.model.Resource;

import java.util.EnumMap;
import java.util.Map;
import java.util.Scanner;

/**
 * Консольный контроллер для управления игроком-человеком.
 */
public class ConsolePlayerController implements GameController {

    private final Scanner scanner;

    public ConsolePlayerController(Scanner scanner) {
        this.scanner = scanner;
    }

    @Override
    public Move chooseMove(GameState state, Player player) {
        int playerId = player.getId();
        System.out.println("\n--- Ход игрока #" + playerId + " (" + player.getName()
                + ") | Фаза: " + state.getPhase() + " | Рука: " + player.getHand() + " ---");

        return switch (state.getPhase()) {
            case INITIAL_SETUP -> readSetupMove(playerId);
            case ROLL_DICE -> {
                System.out.print("Нажмите Enter для броска кубиков...");
                scanner.nextLine();
                yield new Move.RollDice(playerId);
            }
            case DISCARD_ON_SEVEN -> readDiscardMove(player);
            case MOVE_ROBBER -> readRobberMove(playerId);
            case MAIN_ACTIONS -> readMainAction(playerId);
            case FINISHED -> new Move.EndTurn(playerId);
        };
    }

    private Move readSetupMove(int playerId) {
        System.out.print("Введите ID узла для поселения и ID ребра для дороги (например: 0 0): ");
        String[] parts = readTokens(2);
        return new Move.SetupSettlementAndRoad(playerId, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
    }

    private Move readDiscardMove(Player player) {
        int left = player.getTotalCards() / 2;
        System.out.println("Выпала 7! Нужно сбросить карт: " + left);
        Map<Resource, Integer> toDiscard = new EnumMap<>(Resource.class);

        while (left > 0) {
            System.out.print("Ресурс (WOOD/BRICK/SHEEP/WHEAT/ORE) и количество (осталось " + left + "): ");
            String[] parts = readTokens(2);
            Resource res = Resource.valueOf(parts[0].toUpperCase());
            int amount = Integer.parseInt(parts[1]);
            if (amount <= 0 || amount > left) {
                throw new IllegalArgumentException("Укажите количество от 1 до " + left);
            }
            toDiscard.put(res, toDiscard.getOrDefault(res, 0) + amount);
            left -= amount;
        }
        return new Move.DiscardCards(player.getId(), toDiscard);
    }

    private Move readRobberMove(int playerId) {
        System.out.print("Введите ID гекса для разбойника и ID жертвы (или 0 без грабежа, например: 3 0): ");
        String[] parts = readTokens(1);
        int hexId = Integer.parseInt(parts[0]);
        Integer victimId = (parts.length >= 2 && Integer.parseInt(parts[1]) > 0)
                ? Integer.parseInt(parts[1])
                : null;
        return new Move.MoveRobber(playerId, hexId, victimId);
    }

    private Move readMainAction(int playerId) {
        System.out.println("Команды: road <edgeId> | settlement <vertexId> | city <vertexId> | "
                + "trade <GIVE> <RECEIVE> | end");
        System.out.print("> ");
        String[] parts = readTokens(1);
        String cmd = parts[0].toLowerCase();

        return switch (cmd) {
            case "road" -> {
                requireArgs(parts, 2, "Формат: road <edgeId>");
                yield new Move.BuildRoad(playerId, Integer.parseInt(parts[1]));
            }
            case "settlement" -> {
                requireArgs(parts, 2, "Формат: settlement <vertexId>");
                yield new Move.BuildSettlement(playerId, Integer.parseInt(parts[1]));
            }
            case "city" -> {
                requireArgs(parts, 2, "Формат: city <vertexId>");
                yield new Move.BuildCity(playerId, Integer.parseInt(parts[1]));
            }
            case "trade" -> {
                requireArgs(parts, 3, "Формат: trade <GIVE> <RECEIVE>");
                yield new Move.TradeWithBankOrPort(
                        playerId,
                        Resource.valueOf(parts[1].toUpperCase()),
                        Resource.valueOf(parts[2].toUpperCase())
                );
            }
            case "end" -> new Move.EndTurn(playerId);
            default -> throw new IllegalArgumentException("Неизвестная команда: " + String.join(" ", parts));
        };
    }

    private String[] readTokens(int minArgs) {
        String line = scanner.nextLine().trim();
        if (line.isEmpty()) {
            throw new IllegalArgumentException("Пустой ввод, повторите команду");
        }
        String[] parts = line.split("\\s+");
        requireArgs(parts, minArgs, "Недостаточно аргументов (ожидается минимум " + minArgs + ")");
        return parts;
    }

    private void requireArgs(String[] parts, int required, String message) {
        if (parts.length < required) {
            throw new IllegalArgumentException(message);
        }
    }
}