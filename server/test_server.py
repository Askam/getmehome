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
        full=hashlib.sha256(b"network").hexdigest()
        (data/(digest+".gz")).write_bytes(b"example")
        (data/(full+".gz")).write_bytes(b"network")
        (data/"current.json").write_text(json.dumps(dict(stations=["71311","71264","73633"],stamp=10,sha256=digest,bytes=7,
            v2=dict(stamp=10,sha256=full,bytes=7),lines=["C01742","C01389"])))
        p=patch.multiple(app,DATA=data,KEY="test-only",DAILY=2,SECOND=5,NEWS_DAILY=50,paused=0,clients={},cache={},
                         news={"at":-1e9,"fetched":0,"body":None,"reason":"","busy":False,"paused":0.0},
                         places={"mtime":None,"stops":{}})
        p.start()
        self.addCleanup(p.stop)
        app.clients=app.collections.OrderedDict()

    def test_static(self):
        for route in ["sources","privacy","terms","licence.pdf","Feed.java","Network.java","Prepare.java","health"]:
            self.assertEqual(call(route)[0],200)
        self.assertEqual(call("v1/metro.gz"),(200,b"example"))
        self.assertEqual(call("v2/network.gz"),(200,b"network"))
        self.assertNotIn("stations",json.loads(call("v1/feed")[1]))
        self.assertEqual(json.loads(call("v2/feed")[1])["sha256"],hashlib.sha256(b"network").hexdigest())
        self.assertEqual(call("v3/feed")[0],404)
        self.assertEqual(call("v1/feed","POST")[0],405)

    def test_stations(self):
        with patch.object(app,"fetch") as f:
            self.assertEqual(call("v1/stops/123")[0],404)
            self.assertEqual(call("v1/stops/71311","HEAD")[0],405)
            app.KEY=""
            self.assertEqual(call("v1/stops/71311")[0],503)
            f.assert_not_called()

    def test_lines(self):
        with patch.object(app,"fetch",return_value={}) as f:
            self.assertEqual(call("v1/stops/71311")[0],200)
            self.assertIn("C01742",f.call_args[0][1])
            self.assertIn("C01371",f.call_args[0][1])

    def test_coalescing(self):
        def fake(s,lines=None):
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
        payload={"Siri":{"ServiceDelivery":{"ResponseTimestamp":"now",
            "StopMonitoringDelivery":[{"MonitoredStopVisit":[visit("C01379"),visit("C00000"),visit("C01742")]}]}}}
        data=app.clean(payload)
        delivery=data["Siri"]["ServiceDelivery"]["StopMonitoringDelivery"][0]
        self.assertEqual(delivery["ResponseTimestamp"],"now")
        self.assertEqual(len(delivery["MonitoredStopVisit"]),1)
        wide=app.clean(payload,app.METRO|{"C01742"})["Siri"]["ServiceDelivery"]["StopMonitoringDelivery"][0]
        self.assertEqual(len(wide["MonitoredStopVisit"]),2)
        self.assertNotIn("unneeded",str(data))
        self.assertIn("sample",str(data))

    # SIMULATED IDFM payload, shaped like disruptions_bulk/disruptions/v2.
    SAMPLE={"lastUpdatedDate":"2026-12-20T20:44:08.408Z","disruptions":[
        {"id":"d1","applicationPeriods":[{"begin":"20261220T220000","end":"20261221T020000"}],
         "lastUpdate":"20261220T210000","cause":"PERTURBATION","severity":"BLOQUANTE",
         "title":"RER A : trafic interrompu","shortMessage":"Trafic interrompu",
         "message":"<p>Trafic interrompu entre A &amp; B.</p><p>Reprise 02h.</p>",
         "impactedSections":[{"lineId":"line:IDFM:C01742","from":{"type":"stop_area","id":"stop_area:IDFM:71311"},
                              "to":{"type":"stop_area","id":"stop_area:IDFM:71264"}}]},
        {"id":"d2","applicationPeriods":[{"begin":"20270301T220000","end":"20270302T020000"}],
         "lastUpdate":"20261220T210000","cause":"TRAVAUX","severity":"BLOQUANTE","title":"Futur","message":""},
        {"id":"d3","applicationPeriods":[{"begin":"20261220T200000","end":"20261221T030000"}],
         "lastUpdate":"x","cause":"PERTURBATION","severity":"PERTURBEE","title":"Bus 58","message":""},
        {"id":"d1","applicationPeriods":[{"begin":"20261220T220000","end":"20261221T020000"}],
         "cause":"PERTURBATION","severity":"BLOQUANTE","title":"doublon","message":""}],
     "lines":[
        {"id":"line:IDFM:C01742","impactedObjects":[
            {"type":"line","id":"line:IDFM:C01742","disruptionIds":["d1"]},
            {"type":"stop_point","id":"stop_point:IDFM:monomodalStopPlace:43198","disruptionIds":["d2"]}]},
        {"id":"line:IDFM:C01378","impactedObjects":[
            {"type":"stop_point","id":"stop_point:IDFM:462962","disruptionIds":["d1"]},
            {"type":"stop_point","id":"stop_point:IDFM:000","disruptionIds":["d2"]}]},
        {"id":"line:IDFM:C00298","impactedObjects":[{"type":"line","id":"line:IDFM:C00298","disruptionIds":["d3"]}]}]}
    NOW=app.traffic.paris("20261220T230000")

    def test_paris_time(self):
        self.assertEqual(app.traffic.paris("20261220T230000"),1797804000000)   # winter, UTC+1
        self.assertEqual(app.traffic.paris("20270701T120000"),1814436000000)   # summer, UTC+2
        self.assertEqual(app.traffic.paris("20270328T030000")-app.traffic.paris("20270328T010000"),3600000)
        self.assertEqual(app.traffic.iso("2026-12-20T20:44:08.408Z"),1797799448000)

    def test_convert(self):
        out=app.traffic.convert(self.SAMPLE,frozenset(["C01742","C01378"]),{"462962":"71311","monomodalStopPlace:43198":"73633"},
                                frozenset(["71311","71264","73633"]),self.NOW)
        d=out["disruptions"]
        self.assertEqual([x["id"] for x in d],["d1"])   # future works, bus and duplicate dropped
        x=d[0]
        self.assertEqual((x["severity"],x["cause"]),("blocking","incident"))
        self.assertEqual(x["impacts"],[{"line":"C01378","stations":["71311"]},{"line":"C01742"}])
        self.assertEqual(x["sections"],[{"line":"C01742","from":"71311","to":"71264"}])
        self.assertEqual(x["text"],"Trafic interrompu entre A & B.\nReprise 02h.")
        self.assertEqual(x["periods"],[[app.traffic.paris("20261220T220000"),app.traffic.paris("20261221T020000")]])
        later=app.traffic.convert(self.SAMPLE,frozenset(["C01742","C01378"]),{},frozenset(),app.traffic.paris("20270301T200000"))
        self.assertEqual([x["id"] for x in later["disruptions"]],["d2"])
        self.assertEqual(later["disruptions"][0]["impacts"],[{"line":"C01378","stations":[],"partial":True},
                                                           {"line":"C01742","stations":[],"partial":True}])
        with self.assertRaises(ValueError):
            app.traffic.convert({},frozenset(),{},frozenset(),0)

    def test_traffic_route(self):
        with patch.object(app,"fetch_news",return_value=self.SAMPLE) as f, \
             patch.object(app.time,"time",return_value=self.NOW/1000):
            with ThreadPoolExecutor(8) as pool:
                results=list(pool.map(call,["v1/traffic"]*8))
            self.assertTrue(all(r[0]==200 for r in results))
            f.assert_called_once()                          # one upstream call for everybody
            body=json.loads(call("v1/traffic")[1])
            self.assertEqual((body["version"],body["status"]),(1,"ok"))
            self.assertEqual([x["id"] for x in body["disruptions"]],["d1"])
        with patch.object(app.time,"time",return_value=self.NOW/1000+app.traffic.STALE+60):
            self.assertEqual(json.loads(call("v1/traffic")[1])["status"],"stale")
        with patch.object(app.time,"time",return_value=self.NOW/1000+app.traffic.EXPIRED+60):
            body=json.loads(call("v1/traffic")[1])
            self.assertEqual((body["status"],body["disruptions"]),("unavailable",[]))

    def test_traffic_failures(self):
        app.KEY=""
        self.assertEqual(json.loads(call("v1/traffic")[1])["reason"],"not_configured")
        app.KEY="test-only"
        app.news["at"]=-1e9
        with patch.object(app,"fetch_news",side_effect=HTTPError("",429,"test-only",{},None)) as f:
            code,body=call("v1/traffic")
            self.assertEqual(code,200)
            self.assertNotIn(b"test-only",body)
            self.assertEqual(json.loads(body)["reason"],"quota")
            app.news["at"]=-1e9
            call("v1/traffic")
            f.assert_called_once()                          # paused after a 429
        app.news.update(at=-1e9,paused=0.0)
        app.NEWS_DAILY=1                                    # already used by the 429 attempt above
        with patch.object(app,"fetch_news",return_value=self.SAMPLE) as f:
            self.assertEqual(json.loads(call("v1/traffic")[1])["reason"],"quota")
            f.assert_not_called()

    def test_traffic_etag(self):
        with patch.object(app,"fetch_news",return_value=self.SAMPLE), \
             patch.object(app.time,"time",return_value=self.NOW/1000):
            result=[]
            body=b"".join(app.application(dict(REQUEST_METHOD="GET",REMOTE_ADDR="192.0.2.9",PATH_INFO="/getmehome/v1/traffic"),
                                          lambda s,h:result.append(dict(h))))
            etag=result[0]["ETag"]
            status=[]
            list(app.application(dict(REQUEST_METHOD="GET",REMOTE_ADDR="192.0.2.9",PATH_INFO="/getmehome/v1/traffic",
                                      HTTP_IF_NONE_MATCH=etag),lambda s,h:status.append(s)))
            self.assertEqual(status[0][:3],"304")

if __name__=="__main__":
    unittest.main()
