package colonists.exception;

/**
 * Исключение, выбрасываемое при попытке выполнить недопустимый ход
 * или нарушить правило игры.
 */
public class InvalidMoveException extends RuntimeException {

    /**
     * Создаёт исключение с поясняющим сообщением.
     *
     * @param message описание ошибки
     */
    public InvalidMoveException(String message) {
        super(message);
    }
}
