"""Offline bridge contract checks; no MQTT, VPS or database changes."""
import json
import unittest
from unittest.mock import patch, Mock
from datetime import datetime, timezone, timedelta
from argparse import Namespace
from mqtt_bridge import measurement_matches_payload, validate_transport, relay_sample_requests


class BridgeContractTest(unittest.TestCase):
    def test_sample_requests_use_specific_non_retained_topic_and_expire(self):
        identity = '12345678-1234-1234-1234-123456789abc'
        item = dict(id=identity, device_id='hydromate-01',
                    expires_at=(datetime.now(timezone.utc)+timedelta(seconds=25)).isoformat())
        client = Mock()
        client.publish.return_value.rc = 0
        sent = {}
        with patch('mqtt_bridge.request', return_value=(200, [item])):
            relay_sample_requests(client, 'http://api:8080', sent, clock=lambda: 10)
            relay_sample_requests(client, 'http://api:8080', sent, clock=lambda: 11)
        self.assertEqual(client.publish.call_count, 1)
        args, kwargs = client.publish.call_args
        self.assertEqual(args[0], 'hydromate/hydromate-01/commands/measure')
        self.assertEqual(kwargs, dict(qos=1, retain=False))
        item['expires_at'] = (datetime.now(timezone.utc)-timedelta(seconds=1)).isoformat()
        with patch('mqtt_bridge.request', return_value=(200, [item])):
            relay_sample_requests(client, 'http://api:8080', sent, clock=lambda: 15)
        self.assertEqual(client.publish.call_count, 1)
        self.assertFalse(sent)

    def test_sampling_rejects_topic_injection_and_survives_previous_backend(self):
        client = Mock()
        with patch('mqtt_bridge.request', return_value=(200, [dict(id='x', device_id='other/commands', expires_at='x')])):
            relay_sample_requests(client, 'http://api:8080', {})
        with patch('mqtt_bridge.request', return_value=(404, {})):
            relay_sample_requests(client, 'http://api:8080', {})
        client.publish.assert_not_called()

    def test_datetime_serialization_and_nulls_are_equivalent(self):
        payload = dict(captured_at='2026-10-14T19:00:00Z', ph=None, water_present=False)
        row = payload | dict(captured_at='2026-10-14T19:00:00.000000Z', id=123)
        self.assertTrue(measurement_matches_payload(row, payload))
        self.assertFalse(measurement_matches_payload(row | dict(ph=0), payload))
        self.assertFalse(measurement_matches_payload(row | dict(captured_at='2026-10-14T19:00:01Z'), payload))

    def test_bridge_sends_its_service_token_and_never_a_user_token_by_default(self):
        import mqtt_bridge
        seen = {}
        class Response:
            status = 200
            def read(self, n): return b'[]'
            def __enter__(self): return self
            def __exit__(self, *a): return False
        def fake_urlopen(req, timeout):
            seen.update({k.lower(): v for k, v in req.header_items()})
            return Response()
        with patch.dict('os.environ', {'HYDROMATE_BRIDGE_TOKEN': 'secret-bridge'}, clear=False),                 patch('mqtt_bridge.urllib.request.urlopen', fake_urlopen):
            os_env = __import__('os').environ
            os_env.pop('HYDROMATE_API_TOKEN', None)
            mqtt_bridge.request('http://api:8080', 'GET', '/api/internal/measurement-requests')
        self.assertEqual(seen['x-hydromate-bridge-token'], 'secret-bridge')
        self.assertNotIn('authorization', seen)

    def test_commands_are_published_with_closed_vocabulary_and_marked_sent(self):
        import mqtt_bridge
        good = dict(id='12345678-1234-1234-1234-123456789abc', device_id='hydromate-01', action='pump_pause',
                    params=dict(seconds=60), expires_at=1030)
        bad = [dict(good, action='pump_on'), dict(good, params=dict(seconds=60, gpio=25)),
               dict(good, device_id='x/commands'), dict(good, expires_at=2000), dict(good, expires_at=999)]
        calls = []
        def fake_request(api, method, suffix, payload=None):
            calls.append((method, suffix))
            return (200, [good] + bad) if method == 'GET' else (200, dict(updated=1))
        client = Mock()
        client.publish.return_value = Mock(rc=mqtt_bridge.mqtt.MQTT_ERR_SUCCESS)
        with patch('mqtt_bridge.request', fake_request):
            mqtt_bridge.relay_commands(client, 'http://api:8080', clock=lambda: 1000)
        client.publish.assert_called_once()
        topic, body = client.publish.call_args.args
        self.assertEqual(topic, 'hydromate/hydromate-01/commands/control')
        self.assertEqual(json.loads(body), dict(v='hm-control-1', id=good['id'], action='pump_pause',
                                                expires_at=1030, seconds=60))
        self.assertIn(('POST', f"/api/internal/commands/{good['id']}/sent"), calls)

    def test_light_command_is_relayed_only_with_a_known_mode(self):
        import mqtt_bridge
        good = dict(id='12345678-1234-1234-1234-123456789abd', device_id='hydromate-01', action='light',
                    params=dict(mode='auto'), expires_at=1030)
        bad = [dict(good, params=dict(mode='blink')), dict(good, params=dict(mode='on', gpio=4)), dict(good, params={})]
        fake_request = lambda api, method, suffix, payload=None: (200, [good] + bad) if method == 'GET' else (200, {})
        client = Mock()
        client.publish.return_value = Mock(rc=mqtt_bridge.mqtt.MQTT_ERR_SUCCESS)
        with patch('mqtt_bridge.request', fake_request):
            mqtt_bridge.relay_commands(client, 'http://api:8080', clock=lambda: 1000)
        client.publish.assert_called_once()
        self.assertEqual(json.loads(client.publish.call_args.args[1]),
                         dict(v='hm-control-1', id=good['id'], action='light', expires_at=1030, mode='auto'))

    def test_command_results_must_come_from_the_same_tower(self):
        import mqtt_bridge
        answer = dict(v='hm-control-1', id='12345678-1234-1234-1234-123456789abc', device_id='hydromate-01',
                      status='accepted', reason='APPLIED')
        with patch('mqtt_bridge.request', return_value=(200, dict(updated=1))) as fake:
            self.assertEqual(mqtt_bridge.forward_command_result('http://api:8080', 'hydromate/hydromate-01/commands/result',
                                                                json.dumps(answer).encode()), 200)
            fake.assert_called_once()
            with self.assertRaises(ValueError):
                mqtt_bridge.forward_command_result('http://api:8080', 'hydromate/other/commands/result', json.dumps(answer).encode())
            with self.assertRaises(ValueError):
                mqtt_bridge.forward_command_result('http://api:8080', 'hydromate/hydromate-01/commands/result', b'x' * 2000)
            self.assertEqual(fake.call_count, 1)

    def test_actuator_state_must_match_exactly_after_conflict(self):
        actuators = dict(pump='RUNNING', alarm=False, dosing_phase='IDLE', pulses_today=[0, 0, 1, 0])
        payload = dict(sequence=7, actuators=actuators)
        self.assertTrue(measurement_matches_payload(dict(payload, id=1), payload))
        self.assertFalse(measurement_matches_payload(dict(payload, actuators=dict(actuators, alarm=True)), payload))
        self.assertFalse(measurement_matches_payload(dict(sequence=7, actuators=None), payload))

    def test_public_mqtt_requires_tls_and_public_api_https(self):
        for host, api in [('broker.example.org', 'https://api.example.org'), ('mosquitto', 'http://api.example.org')]:
            with self.assertRaises(ValueError):
                validate_transport(Namespace(host=host, api=api, ca=None))
        validate_transport(Namespace(host='broker.example.org', api='https://api.example.org', ca='private-ca.pem'))
        validate_transport(Namespace(host='mosquitto', api='http://api:8080', ca=None))
        validate_transport(Namespace(host='192.168.1.20', api='http://127.0.0.1:8000', ca=None))

    def test_credentials_in_api_url_are_rejected(self):
        with self.assertRaises(ValueError):
            validate_transport(Namespace(host='localhost', api='https://user:password@example.org', ca=None))


if __name__ == '__main__':
    unittest.main()
