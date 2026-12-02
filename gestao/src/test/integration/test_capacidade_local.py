"""Integração HTTP/PostgreSQL local: python3 gestao/src/test/integration/test_capacidade_local.py.

Requer API local em localhost:8080, container gestao-atelie-postgres e bcrypt.
Cria usuários isolados e remove os dados de teste ao final.
"""
import concurrent.futures
import json
import pathlib
import subprocess
import unittest
import urllib.error
import urllib.request
import uuid

import bcrypt

ROOT = pathlib.Path(__file__).resolve().parents[4]
CONFIG = ROOT / 'gestao/src/main/resources/application.properties'
BASE = 'http://localhost:8080/api/v1'


def sql(query):
    return subprocess.check_output(['docker', 'exec', '-i', 'gestao-atelie-postgres', 'psql',
                                    '-v', 'ON_ERROR_STOP=1', '-U', 'atelie', '-d', 'atelie', '-Atq'],
                                   input=query, text=True).strip()


class CapacidadeLocalTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.prefix = 'capacidade-' + uuid.uuid4().hex
        cls.emails = [cls.prefix + '-a@example.com', cls.prefix + '-b@example.com']
        password = bcrypt.hashpw(b'Local123!', bcrypt.gensalt(rounds=12)).decode()
        cls.ids = []
        cls.addClassCleanup(cls.limpar_dados)
        for email in cls.emails:
            id_ = sql("INSERT INTO usuarios (usu_nome,email,usu_senha,usu_provider,usu_ativo,usu_data_cadastro,usu_data_atualizacao) "
                      f"VALUES ('Teste capacidade','{email}','{password}','LOCAL',true,now(),now()) RETURNING id;")
            cls.ids.append(int(id_))
        config = dict(line.strip().split('=', 1) for line in CONFIG.read_text().splitlines()
                      if '=' in line and not line.lstrip().startswith('#'))
        cls.key = config['app.security.mobile-client-key']
        cls.tokens = []
        for email in cls.emails:
            status, body = cls.request('POST', '/auth/app/login', {'email': email, 'senha': 'Local123!'}, None)
            if status != 200:
                raise RuntimeError(f'Login de teste falhou: {status} {body}')
            cls.tokens.append(body['data']['token'])

    @classmethod
    def limpar_dados(cls):
        if not getattr(cls, 'ids', None):
            return
        ids = ','.join(map(str, cls.ids))
        sql(f'DELETE FROM servicos WHERE usuario_id IN ({ids}); DELETE FROM atelies WHERE ate_usuario_id IN ({ids}); DELETE FROM usuarios WHERE id IN ({ids});')

    @classmethod
    def request(cls, method, path, body=None, token=None):
        headers = {'Accept': 'application/json', 'Content-Type': 'application/json',
                   'User-Agent': 'Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Safari/537.36',
                   'X-Client-Type': 'mobile', 'X-Client-Key': cls.key}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        request = urllib.request.Request(BASE + path, data=json.dumps(body).encode() if body is not None else None,
                                         headers=headers, method=method)
        try:
            response = urllib.request.urlopen(request, timeout=30)
        except urllib.error.HTTPError as exc:
            response = exc
        with response:
            raw = response.read().decode()
            try:
                parsed = json.loads(raw) if raw else None
            except ValueError:
                parsed = raw
            return response.status, parsed

    def test_concorrencia_edicao_limite_e_isolamento(self):
        token, outro = self.tokens
        date = '2099-07-15'
        data = {'descricao': 'Teste capacidade', 'dataEntregaPrevista': date, 'valor': 10, 'urgente': False}
        def criar(_):
            return self.request('POST', '/servicos', data, token)[0]
        with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
            results = list(pool.map(criar, range(8)))
        self.assertEqual(results.count(201), 5, results)
        self.assertEqual(results.count(422), 3, results)
        status, body = self.request('GET', '/servicos/capacidade-entregas?inicio=2099-07-01&fim=2099-07-31', token=token)
        self.assertEqual(status, 200, body)
        self.assertEqual(body['data'], {'limite': 5, 'dias': [{'data': date, 'quantidade': 5}]})
        status, body = self.request('GET', '/servicos/capacidade-entregas?inicio=2099-07-01&fim=2099-07-31', token=outro)
        self.assertEqual(body['data']['dias'], [])
        id_ = int(sql(f'SELECT min(id) FROM servicos WHERE usuario_id={self.ids[0]};'))
        self.assertEqual(self.request('PUT', '/servicos/' + str(id_), data, token)[0], 200)
        moved = {**data, 'dataEntregaPrevista': '2099-07-16'}
        self.assertEqual(self.request('PUT', '/servicos/' + str(id_), moved, token)[0], 200)
        status, body = self.request('GET', '/servicos/capacidade-entregas?inicio=2099-07-01&fim=2099-07-31', token=token)
        self.assertEqual(body['data']['dias'], [{'data': date, 'quantidade': 4}, {'data': '2099-07-16', 'quantidade': 1}])
        self.assertEqual(self.request('PUT', '/servicos/' + str(id_), data, token)[0], 200)
        self.assertEqual(self.request('PUT', '/atelie', {'limiteDiarioEntregas': 0}, token)[0], 422)
        self.assertEqual(self.request('PUT', '/atelie', {'limiteDiarioEntregas': 2}, token)[0], 200)
        self.assertEqual(self.request('POST', '/servicos', data, token)[0], 422)
        self.assertEqual(self.request('PUT', '/atelie', {'limiteDiarioEntregas': 6}, token)[0], 200)
        self.assertEqual(self.request('POST', '/servicos', data, token)[0], 201)
        self.assertEqual(self.request('DELETE', '/servicos/' + str(id_), token=token)[0], 204)
        self.assertEqual(self.request('POST', '/servicos', data, token)[0], 201)
        self.assertEqual(self.request('POST', '/servicos', data, outro)[0], 201)


if __name__ == '__main__':
    unittest.main()
