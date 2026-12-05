package colonists.model;

/**
 * Типы портов для обмена ресурсов (общий 3:1 и ресурсные 2:1).
 */
public enum PortType {
    GENERIC_3_TO_1("Общий порт (3:1)", null, 3),
    WOOD_2_TO_1("Порт дерева (2:1)", Resource.WOOD, 2),
    BRICK_2_TO_1("Порт глины (2:1)", Resource.BRICK, 2),
    SHEEP_2_TO_1("Порт шерсти (2:1)", Resource.SHEEP, 2),
    WHEAT_2_TO_1("Порт зерна (2:1)", Resource.WHEAT, 2),
    ORE_2_TO_1("Порт руды (2:1)", Resource.ORE, 2);

    private final String title;
    private final Resource specificResource;
    private final int rate;

    PortType(String title, Resource specificResource, int rate) {
        this.title = title;
        this.specificResource = specificResource;
        this.rate = rate;
    }

    /**
     * Возвращает название порта.
     *
     * @return название порта
     */
    public String getTitle() {
        return title;
    }

    /**
     * Возвращает ресурс порта 2:1 или {@code null} для общего порта 3:1.
     *
     * @return ресурс или null
     */
    public Resource getSpecificResource() {
        return specificResource;
    }

    /**
     * Возвращает курс обмена (сколько одинаковых карт нужно отдать за 1 карту другого ресурса).
     *
     * @return курс обмена
     */
    public int getRate() {
        return rate;
    }

    /**
     * Проверяет, применим ли порт для обмена указанного ресурса.
     *
     * @param resource отдаваемый ресурс
     * @return {@code true}, если порт подходит
     */
    public boolean supports(Resource resource) {
        if (resource == null) {
            return false;
        }
        return specificResource == null || specificResource == resource;
    }

    @Override
    public String toString() {
        return title;
    }
}