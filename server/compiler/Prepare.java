import getmehome.needaname.fr.Feed;
import getmehome.needaname.fr.Network;
import java.io.*;
import java.util.*;

// Prepare archive output stamp [full]. Without "full": legacy metro file
// (IDFM-2) for app 1.3.0. With it: metro, RER, Transilien, tram, Noctilien.
// Prints the station numbers, then "L:" and each line code kept.
public class Prepare {
    public static void main(String[] args) throws Exception {
        File archive = new File(args[0]);
        File output = new File(args[1]);
        long stamp = Long.parseLong(args[2]);
        boolean full = args.length > 3 && args[3].equals("full");
        Feed.compile(archive, output, stamp, full);
        Network n = new Network(new FileInputStream(output), Network.service(System.currentTimeMillis()));
        if (!n.valid || n.stations.size() < 300 || n.stamp != stamp)
            throw new IOException("Incomplete feed or invalid service date");
        TreeSet<String> lines = new TreeSet<>();
        for (Map<String,Object> station : n.list())
            lines.addAll(Arrays.asList(station.get("lines").toString().split(" · ")));
        int metro = 0, rer = 0, tram = 0, night = 0;
        for (String l : lines) {
            if (l.matches("M[0-9]+B?")) metro++;
            if (l.startsWith("RER ")) rer++;
            if (l.matches("T[0-9]+[ab]?")) tram++;
            if (l.matches("N[0-9]+")) night++;
        }
        if (metro < 16) throw new IOException("Missing metro lines");
        if (full && (rer < 5 || tram < 10 || night < 30 || n.stations.size() < 1000))
            throw new IOException("Missing RER, tram or Noctilien lines");
        for (String id : n.stations.keySet()) {
            if (!id.matches("IDFM:[0-9]{1,10}")) throw new IOException("Bad ID");
            System.out.println(id.substring(5));
        }
        if (full)
            for (String code : Network.LINES.keySet()) {
                if (!code.matches("C[0-9]{5}")) throw new IOException("Bad line");
                System.out.println("L:" + code);
            }
    }
}
