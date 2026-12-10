package colonists.model;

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

    public String getTitle() {
        return title;
    }

    public Resource getSpecificResource() {
        return specificResource;
    }

    public int getRate() {
        return rate;
    }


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