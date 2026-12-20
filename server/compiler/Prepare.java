import getmehome.needaname.fr.Feed;
import getmehome.needaname.fr.Network;
import java.io.*;
import java.util.*;

public class Prepare {
    public static void main(String[] args) throws Exception {
        File archive = new File(args[0]);
        File output = new File(args[1]);
        long stamp = Long.parseLong(args[2]);
        Feed.compile(archive, output, stamp);
        Network n = new Network(new FileInputStream(output), Network.service(System.currentTimeMillis()));
        if (!n.valid || n.stations.size() < 300 || n.stamp != stamp)
            throw new IOException("Incomplete feed or invalid service date");
        TreeSet<String> lines = new TreeSet<>();
        for (Map<String,Object> station : n.list())
            lines.addAll(Arrays.asList(station.get("lines").toString().split(" · ")));
        if (lines.size() < 16) throw new IOException("Missing metro lines");
        for (String id : n.stations.keySet()) {
            if (!id.matches("IDFM:[0-9]{1,10}")) throw new IOException("Bad ID");
            System.out.println(id.substring(5));
        }
    }
}
