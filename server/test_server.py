import hashlib
import json
import tempfile
import time
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from unittest.mock import patch
from urllib.error import HTTPError

import app

def call(path,method="GET",ip="192.0.2.1"):
    result=[]
    body=b"".join(app.application(dict(REQUEST_METHOD=method,REMOTE_ADDR=ip,
                  PATH_INFO="/getmehome/"+path),lambda status,headers:result.append(status)))
    return int(result[0][:3]),body

class ServerTests(unittest.TestCase):
    def setUp(self):
        tmp=tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        data=Path(tmp.name)
        digest=hashlib.sha256(b"example").hexdigest()
        (data/(digest+".gz")).write_bytes(b"example")
        (data/"current.json").write_text(json.dumps(dict(stations=["71311","71264","73633"],stamp=10,sha256=digest,bytes=7)))
        p=patch.multiple(app,DATA=data,KEY="test-only",DAILY=2,SECOND=5,paused=0,clients={},cache={})
        p.start()
        self.addCleanup(p.stop)
        app.clients=app.collections.OrderedDict()

    def test_static(self):
        for route in ["sources","privacy","terms","licence.pdf","Feed.java","Network.java","Prepare.java","health"]:
            self.assertEqual(call(route)[0],200)
        self.assertEqual(call("v1/metro.gz"),(200,b"example"))
        self.assertNotIn("stations",json.loads(call("v1/feed")[1]))
        self.assertEqual(call("v1/feed","POST")[0],405)

    def test_stations(self):
        with patch.object(app,"fetch") as f:
            self.assertEqual(call("v1/stops/123")[0],404)
            self.assertEqual(call("v1/stops/71311","HEAD")[0],405)
            app.KEY=""
            self.assertEqual(call("v1/stops/71311")[0],503)
            f.assert_not_called()

    def test_coalescing(self):
        def fake(s):
            time.sleep(.03)
            return {"station":s}
        with patch.object(app,"fetch",side_effect=fake) as f:
            with ThreadPoolExecutor(8) as pool:
                results=list(pool.map(call,["v1/stops/71311"]*8))
            self.assertTrue(all(r[0]==200 for r in results))
            f.assert_called_once()
            self.assertEqual(call("v1/stops/71264")[0],200)
            app.cache.clear()
            self.assertEqual(call("v1/stops/73633")[0],429)
            self.assertEqual(f.call_count,2)

    def test_backend(self):
        with patch.object(app,"fetch",side_effect=HTTPError("",429,"test-only",{},None)) as f:
            code,body=call("v1/stops/71311")
            self.assertEqual(code,429)
            self.assertNotIn(b"test-only",body)
            self.assertEqual(call("v1/stops/71264")[0],429)
            f.assert_called_once()

    def test_client(self):
        for i in range(30):
            self.assertEqual(call("v1/feed")[0],200)
        self.assertEqual(call("v1/feed")[0],429)
        self.assertEqual(call("v1/feed",ip="192.0.2.2")[0],200)

    def test_limit(self):
        app.SECOND=1
        self.assertTrue(app.reserve())
        self.assertFalse(app.reserve())

    def test_fields(self):
        def visit(code):
            return {"MonitoredVehicleJourney":{"LineRef":{"value":"STIF:Line::"+code+":"},
                    "VehicleRef":"unneeded","MonitoredCall":{"ExpectedDepartureTime":"sample"}}}
        data=app.clean({"Siri":{"ServiceDelivery":{"ResponseTimestamp":"now",
            "StopMonitoringDelivery":[{"MonitoredStopVisit":[visit("C01379"),visit("C00000")]}]}}})
        delivery=data["Siri"]["ServiceDelivery"]["StopMonitoringDelivery"][0]
        self.assertEqual(delivery["ResponseTimestamp"],"now")
        self.assertEqual(len(delivery["MonitoredStopVisit"]),1)
        self.assertNotIn("unneeded",str(data))
        self.assertIn("sample",str(data))

if __name__=="__main__":
    unittest.main()
