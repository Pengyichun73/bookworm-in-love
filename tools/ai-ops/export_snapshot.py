import argparse
import datetime
import json
import os
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description="只读导出本机 AI 运营快照，不调用模型、不修改数据库")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=13307)
    parser.add_argument("--output", type=Path)
    arguments = parser.parse_args()
    workspace = Path(__file__).resolve().parents[2]
    private = (workspace / "frontend/.design/ai-ops").resolve()
    destination = (arguments.output or private / ("snapshot-" + datetime.datetime.now().strftime("%Y%m%d-%H%M%S") + ".json")).resolve()
    if not destination.is_relative_to(private) or destination.suffix != ".json":
        parser.error("输出必须位于本项目 frontend/.design/ai-ops 下且为 JSON")
    username = os.environ.get("AI_OPS_MYSQL_USER")
    password = os.environ.get("AI_OPS_MYSQL_PASSWORD")
    if not username or not password:
        parser.error("请通过当前进程环境变量 AI_OPS_MYSQL_USER 和 AI_OPS_MYSQL_PASSWORD 提供只读账号，不在命令行填写密码")
    try:
        import pymysql
    except ImportError:
        parser.error("缺少 PyMySQL；复用现有项目工具环境或按 requirements.txt 手动安装，本脚本不会自动安装")
    if destination.exists():
        parser.error("输出文件已存在，不覆盖既有快照")
    connection = None
    try:
        connection = pymysql.connect(host=arguments.host, port=arguments.port, user=username, password=password,
                                     database="tingshu_ai", charset="utf8mb4", autocommit=False,
                                     connect_timeout=5, read_timeout=15, write_timeout=15,
                                     cursorclass=pymysql.cursors.DictCursor)
        with connection.cursor() as cursor:
            cursor.execute("SET TRANSACTION READ ONLY")
            cursor.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT")
            cursor.execute("SELECT s.source_kind,s.source_id,r.title,s.desired_revision,s.active_revision,r.state,s.withdrawn,"
                           "s.source_time,s.synced_at FROM ai_kb_source_state s "
                           "LEFT JOIN ai_kb_revision r ON r.id=s.desired_revision "
                           "LEFT JOIN ai_kb_document d ON s.source_kind='faq' AND d.id=s.source_id "
                           "WHERE s.source_kind<>'faq' OR (d.id IS NOT NULL AND d.owner_user_id IS NULL) "
                           "ORDER BY s.source_time DESC,s.source_kind,s.source_id LIMIT 500")
            sources = cursor.fetchall()
            cursor.execute("SELECT r.id,r.source_kind,r.source_id,r.state,r.attempts,r.cleanup_state,r.last_error,"
                           "r.create_time,r.activated_at FROM ai_kb_revision r "
                           "LEFT JOIN ai_kb_document d ON r.source_kind='faq' AND d.id=r.source_id "
                           "WHERE r.source_kind<>'faq' OR (d.id IS NOT NULL AND d.owner_user_id IS NULL) "
                           "ORDER BY r.id DESC LIMIT 500")
            revisions = cursor.fetchall()
            cursor.execute("SELECT id,helpful,question,reason,trace_id,create_time FROM ai_feedback ORDER BY id DESC LIMIT 200")
            feedback = cursor.fetchall()
        connection.rollback()
        payload = {"generatedAt": datetime.datetime.now(datetime.timezone.utc).isoformat(),
                   "sources": sources, "revisions": revisions, "feedback": feedback}
        private.mkdir(parents=True, exist_ok=True)
        with destination.open("x", encoding="utf-8") as output:
            json.dump(payload, output, ensure_ascii=False, default=str, indent=2)
        print("只读快照已保存至项目忽略目录：" + str(destination.relative_to(workspace)))
        print("仅含有界来源、版本元数据和反馈；未导出正文、向量、用户 ID、回答摘要或凭据。请勿提交或上传此文件。")
    except Exception as failure:
        raise SystemExit("导出未完成（" + type(failure).__name__ + "）；未修改数据库，请核对只读权限、连接和既有迁移。未输出凭据或原始数据库错误。") from None
    finally:
        if connection is not None:
            connection.close()


if __name__ == "__main__":
    main()
