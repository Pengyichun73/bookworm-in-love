import os
import tomllib
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import urlsplit

from .errors import LyricError


@dataclass(frozen=True)
class Config:
    path: Path
    workspace: Path
    owner_id: int
    base_url: str
    token_env: str
    allow_publish: bool
    timeout: int
    tolerance_ms: int
    agent_config: Path
    sources: dict

    @classmethod
    def load(cls, filename):
        path = Path(filename).expanduser().resolve()
        with path.open('rb') as source:
            data = tomllib.load(source)
        platform = data.get('platform', {})
        base = platform.get('base_url', 'http://127.0.0.1:8500').rstrip('/')
        url = urlsplit(base)
        local = url.hostname in ('127.0.0.1', 'localhost', '::1')
        if url.username or url.password or url.query or url.fragment or url.scheme not in ('http', 'https'):
            raise LyricError('invalid_config', '平台地址必须是不含凭据、查询参数的 HTTP(S) 地址')
        if not local and (url.scheme != 'https' or platform.get('allow_remote_https') is not True):
            raise LyricError('remote_disabled', '默认只连接本机平台；远程 HTTPS 须显式启用')
        directory = (path.parent / data.get('workspace', {}).get('directory', '.private')).resolve()
        tolerance = float(data.get('matching', {}).get('duration_tolerance_seconds', 2))
        if not 0 <= tolerance <= 30:
            raise LyricError('invalid_config', '时长容差须在 0 至 30 秒内')
        owner = data.get('personal', {}).get('user_id', 0)
        if not isinstance(owner, int) or isinstance(owner, bool) or owner < 0:
            raise LyricError('invalid_owner', 'personal.user_id 必须是平台的正整数账号编号或未配置值 0')
        return cls(path, directory, owner, base,
                   platform.get('token_env', 'BOOKWORM_LYRICS_TOKEN'), platform.get('allow_publish') is True,
                   max(1, min(120, int(platform.get('timeout_seconds', 30)))), round(tolerance * 1000),
                   Path(data.get('metadata', {}).get('agent_config', '~/.codex/config.toml')).expanduser().resolve(),
                   data.get('sources', {}))

    def require_owner(self):
        if self.owner_id <= 0:
            raise LyricError('owner_unconfigured', '请先配置 personal.user_id，未绑定个人账号时拒绝处理任务')

    def token(self):
        self.require_owner()
        value = os.environ.get(self.token_env, '')
        if not value:
            raise LyricError('token_missing', f'缺少环境变量 {self.token_env}，不会读取其他应用的登录状态')
        return value

    def source(self, source_id):
        value = self.sources.get(source_id)
        if not value or value.get('kind') not in ('local', 'https'):
            raise LyricError('source_unknown', '未配置相应的歌词来源')
        if value.get('storage_authorized') is not True or not value.get('license') or not value.get('authorization_reference'):
            raise LyricError('source_not_authorized', '来源须填写许可、授权依据，并显式确认允许存储')
        return {'id': source_id, **value}
