# agent-collab-demo (toy)

一个最小可运行的本地 Ollama 学习示例（LangChain4j ReAct + tools）。

- 入口：`org.sn.demo.toy.LangChain4jReactToy`
- 配置：`src/main/resources/toy.properties`

## 运行

确保本机 Ollama 已启动，并已拉取模型（例如 `ollama pull llama3.1`），然后执行：

```powershell
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.LangChain4jReactToy"
```
