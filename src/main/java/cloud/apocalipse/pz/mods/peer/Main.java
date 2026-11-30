package cloud.apocalipse.pz.mods.peer;

/** Client entry point discovered by ZombieBuddy. */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        try {
            Class.forName("cloud.apocalipse.pz.api.peer.PeerEvents", false, Main.class.getClassLoader());
            PlayerMessageListener.register();
        } catch (ClassNotFoundException | LinkageError unavailable) {
            System.out.println("[ApocBR-Peer] Java listener requires a compatible ApocalipseBR patches agent: " + unavailable);
            return;
        }
        try {
            ZombieMessageListener.register();
        } catch (LinkageError unavailable) {
            System.out.println("[ApocBR-Peer] Java zombie listeners require an agent with Java events: " + unavailable);
        }
    }
}
