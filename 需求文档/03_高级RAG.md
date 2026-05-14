# 高级RAG

> 文档定位：这是高级 RAG 策略调研和设计说明。当前项目已实现部分能力，最终以 `system-server`、`ai-agent-service` 和根目录 `README.md` 为准。

1. 前索引 （查询向量库之前）

   1. 摘要索引

      1. 痛点

         1. 处理大量文档时，需要快速定位所需信息。
         2. 处理包括文本和表格这种半结构数据时文本拆分可能会分解表从而损坏检索数据，嵌入表可能会给语义相似性搜索带来挑战

      2. 解决思路

         1. 让大模型为每一个块生成一个摘要，并存放在摘要数据库中
            1. 假如400大小的文本压缩后是100大小，将100大小的摘要数据存到向量数据库中并记录原始数据关联关系，将400大小的原始数据存到其他存储介质
            2. 在检索时，通过摘要数据找到相关的摘要，再回溯到原始文档中去
            3. 将原始文本块作为上下文发送给大模型以获取答案

      3. 代码逻辑：

         1. 加载多个不同来源的文本内容(doc|html)生成多个document对象

         2. 使用递归分片处理类开并发处理document对象文本进行切割

         3. 对每一段数据调用大模型(选则一个靠谱的压缩模型)，让大模型总结文档 (总结的数据就是压缩后的数据)

            ```shell
            ### 提示词
            总结下面的文档:\n\n{doc}
            ```

         4. 准备一个向量数据库用来存摘要之后的数据

         5. 准备一个内存数据库存放原文档

         6. 初始化多向量检索器(结合向量存储和文档存储) ,检索器对象接收参数有向量数据库对象，内存数据库对象
            ```python
            from langchain.retrievers import MultiVectorRetriever
            
            id_key = "doc_id"
            # 多用检索器  在两个数据库当中   源数据当中 存一个id数据
            retriever = MultiVectorRetriever(
                # 存摘要之后的内容
                vectorstore=vectorstore,
                # 存源文档
                byte_store=byte_store,
                id_key=id_key
            )
            
            
            ```

         7. 将数据集进行关联
            ```python
            # 给每个文档生成id
            doc_ids = [str(uuid.uuid4()) for i in docs]
            
            # 创建摘要文档列表（包含元数据） metadata可以用来关联原始文档和摘要文档会自动找到匹配关系
            summary_docs = [
                Document(page_content=s, metadata={id_key: doc_ids[i]}) for i, s in enumerate(summaries)
            ]
            ```

         8. 保存向量数据，保存内存数据 (存到哪个介质比较合适?)
            ```python
            
            # 把摘要内容存在向量数据库
            retriever.vectorstore.add_documents(summary_docs)
            # 把源文档存在字节数据库
            retriever.docstore.mset(list(zip(doc_ids, docs)))
            ```

         9. 检索测试

            1. 通过关联关系查
               ```python
               	
               # 执行相似性搜索测试
               sub_docs = retriever.vectorstore.similarity_search("病假的请假流程?")
               print("-------------匹配的摘要内容--------------")
               print(sub_docs[0])
               
               # 获取第一个匹配摘要的ID
               matched_id = sub_docs[0].metadata[id_key]
               print(matched_id)
               # 通过ID获取原始文档
               original_doc = retriever.docstore.mget([matched_id])
               print("-------------对应的原始文档--------------")
               print(original_doc)
               ```

            2. 直接获取
               ```python
               
               prompt = ChatPromptTemplate.from_template("根据下面的文档回答问题:\n\n{doc}\n\n问题: {question}")
               # 生成问题回答链
               chain = RunnableMap({
                   # retriever.get_relevant_documents(x["question"])  得到的什么数据
                   "doc": lambda x: retriever.invoke(x["question"]),
                   "question": lambda x: x["question"]
               }) | prompt | llm | StrOutputParser()
               
               # 生成问题回答
               query = "病假的请假流程?"
               answer = chain.invoke({"question": query})
               print("-------------回答--------------")
               print(answer)
               
               
               retrieved_docs = retriever.invoke(query)
               print("-------------检索到的文档--------------")
               print(retrieved_docs)
               ```

   2. 父子索引 （用的多一些）

      1. 痛点 （在利用大模型进行文档检索的时候，尝尝会有相互矛盾的需求）

         1. 可能希望较小的文档块，以便它们嵌入以后能够最准确的反映出文档的含义，如果文档太大，嵌入就失去了意义
         2. 可能希望得到较大的文档块以保留较多的内容，然后将他们发送给大模型以便得到最全面且正确的答案

      2. 解决思路：

         1. 父索引按大的 1000 分割 
         2. 对父索引的数据再次切割成  400 的子索引
         3. 对搜索的问题如果有多个子索引指向了相同的父索引，就使用父索引
         4. 子索引存储为了精确索引存储到向量库，子索引拿到父索引为给大模型更全面的数据来回答

      3. 代码逻辑

         1. 加载文档生成document对象

         2. 对当前数据进行拆分

            1. 创建父文档分割器（1000）
               ```python
               # 创建主文档分割器
               parent_splitter = RecursiveCharacterTextSplitter(chunk_size=1000)
               ```

            2. 创建子文档分割器（200）
               ```python
               # 创建子文档分割器
               child_splitter = RecursiveCharacterTextSplitter(chunk_size=400)
               ```

            3. 初始化嵌入模型
               ```python
               # 初始化嵌入模型
               embeddings_model = HuggingFaceEmbeddings(model_name=embedding_model_path)
               ```

            4. 创建向量数据库对象 
               ```python
               vectorstore = Chroma(collection_name="split_parents", embedding_function=embeddings_model)
               ```

            5. 创建mysql存储对象
               ```python
               # 初始化内存字节存储（用于存储原始文档）
               # store = InMemoryByteStore()
               # 创建 MySQL 存储对象
               store = MySQLStore(host="localhost", user="root", password="root", database="langchain_db")
               ```

            6. 创建付文档检索器
               ```python
               # 创建父文档检索器
               retriever = ParentDocumentRetriever(
                   vectorstore=vectorstore,
                   docstore=store,
                   child_splitter=child_splitter,
                   parent_splitter=parent_splitter,
                   search_kwargs={"k": 1}
               )
               ```

            7. 添加文档
               ```python
               # 添加文档集
               retriever.add_documents(docs)
               ```

            8. 测试
               ```python
               
               # 创建模型
               llm = ChatOpenAI(
                   model="qwen-plus",
                   api_key=os.getenv("DASHSCOPE_API_KEY"),
                   base_url=os.getenv("DASHSCOPE_BASE_URL")
               )
               
               # 创建 prompt 模板
               template = """请根据下面给出的上下文来回答问题:
               {context}
               问题: {question}
               """
               
               # 由模板生成 prompt
               prompt = ChatPromptTemplate.from_template(template)
               
               # 创建 chain
               chain = RunnableMap({
                   "context": lambda x: retriever.invoke(x["question"]),
                   "question": lambda x: x["question"]
               }) | prompt | llm | StrOutputParser()
               
               print("------------模型回复------------------------")
               
               response = chain.invoke({"question": "天才AI少女是谁？"})
               print(response)
               
               # 关闭 MySQL 连接
               store.close()
               ```

         3. 遇到问题：

            1. 默认分割数是200，重复分割数是200，分割不完了

   3. 假设性问题索引 （会改变文档语义，一般不会用这种方式去做）

      1. 文档分段时，对每一段的数据利用大模型生成一个或多个问题，这些问题与这片数据是强相关的（先把问题和答案预设好，问题存在向量，答案存文档）

      2. 解决思路

         1. 让大模型为每一块生成3个假设性问题，并将这些问题以向量形式嵌入
         2. 在运行时，针对这个问题向量的索引进行查询搜索（用问题向量替换文档的块向量）
         3. 检索后将原始文本作为上下文发送给大模型以获取答案

      3. 代码编写

         1. 初始化文档列表并切块

            ```python
            # 初始化文档加载器列表
            loader = TextLoader("deepseek介绍.txt", encoding="utf-8")
            docs = loader.load()
            
            # 初始化递归文本分割器（设置块大小和重叠）
            text_splitter = RecursiveCharacterTextSplitter(chunk_size=1024, chunk_overlap=100)
            docs = text_splitter.split_documents(docs)
            ```

         2. 定义假设性问题提示词
            ```python
            # 提示词
            prompt = ChatPromptTemplate.from_template(
                """请基于以下文档生成3个假设性问题（必须使用JSON格式）:
                {doc}
            
                要求：
                1. 输出必须为合法JSON格式，包含questions字段
                2. questions字段的值是包含3个问题的数组
                3. 使用中文提问
                示例格式：
                {{
                    "questions": ["问题1", "问题2", "问题3"]
                }}"""
            )
            ```

         3. 对每个分片生成假设性问题

            ````python
            class HypotheticalQuestions(BaseModel):
                """生成假设性问题"""
                # Field  ... 必传字段  问题必须是列表  对接受的数据进行效验限制
                questions: List[str] = Field(..., description="List of questions")
                
            # 创建假设性问题链
            chain = (
                    {"doc": lambda x: x.page_content}
                    | prompt
                    # 将LLM输出构建为字符串列表
                    | llm.with_structured_output(HypotheticalQuestions)
                    # 提取问题列表
                    | (lambda x: x.questions)
            )
            # 在单个文档上调用链输出问题列表：
            print(chain.invoke(docs[0]))
            
            # 批量处理所有文档生成假设性问题（最大并行数5）
            hypothetical_questions = chain.batch(docs, {"max_concurrency": 5})
            print(hypothetical_questions)
            ````

         4. 向量数据库存储问题向量，内存存完成分片数据

            ```python
            
            # 初始化Chroma向量数据库（存储生成的问题向量）
            vectorstore = Chroma(
                collection_name="hypo-questions", embedding_function=embeddings_model
            )
            
            # 初始化内存存储（存储原始文档）
            store = InMemoryByteStore()
            
            id_key = "doc_id"  # 文档标识键名
            
            # 配置多向量检索器
            retriever = MultiVectorRetriever(
                vectorstore=vectorstore,
                byte_store=store,
                id_key=id_key,
            )
            
            # 为每个原始文档生成唯一ID
            doc_ids = [str(uuid.uuid4()) for _ in docs]
            
            # 将生成的问题转换为带元数据的文档对象
            question_docs = []
            for (i, question_list) in enumerate(hypothetical_questions):
                question_docs.extend(
                    [Document(page_content=s, metadata={id_key: doc_ids[i]}) for s in question_list]
                )
            
            retriever.vectorstore.add_documents(question_docs)  # 将问题文档存入向量数据库
            retriever.docstore.mset(list(zip(doc_ids, docs)))  # 将原始文档存入字节存储（通过ID关联）
            
            ```

         5. 测试

            ```python
            # 执行相似性搜索测试
            query = "deepseek受到哪些攻击？"
            sub_docs = retriever.vectorstore.similarity_search(query)
            print(sub_docs)
            
            
            prompt1 = ChatPromptTemplate.from_template("根据下面的文档回答问题:\n\n{doc}\n\n问题: {question}")
            
            # 生成问题回答链
            chain = RunnableMap({
                "doc": lambda x: retriever.invoke(x["question"]),
                "question": lambda x: x["question"]
            }) | prompt1 | llm | StrOutputParser()
            
            # 生成问题回答
            answer = chain.invoke({"question": query})
            print("-------------回答--------------")
            print(answer)
            ```

         6. 遇到问题

            1. json格式化问题

               1. 使用 pydantic 对格式做限定

               ```python
               class HypotheticalQuestions(BaseModel):
                   """生成假设性问题"""
                   # Field  ... 必传字段  问题必须是列表  对接受的数据进行效验限制
                   questions: List[str] = Field(..., description="List of questions")
               ```

   4. 元数据索引

      1. 痛点：对于大量的文档仅仅依赖语义相似性有时候不够用，比如在医学文献数据库中查找关于糖尿病的资料时，但数据库中也充斥着大量关于糖尿病并发症的信息，仅仅靠向量相似性，可能会检索出许多与你的魔表并不完全相关的文档

      2. 解决思路

         1. 存入数据之前先给数据打标签（作者，时间等一些标签），元数据里存字段

         2. 元数据是对应文档的一种属性描述

            ```shell
              topic: 人工智能, 区块链, 云计算, 大数据
              author: 作者A, 作者B, 作者C
              year: 2022, 2023, 2024
            ```

         3. 可以通过标签先对文档进行过滤，然后再进行相似性检索
            英文的元数据要比中文监测的结果要准确

         4. langchain中使用SelfQueryRetriever子查询检索器实现

      3. 代码

         1. 先给文档添加元数据字段 （AttributeInfo 添加属性）

            ```python
            from langchain_core.documents import Document
            from langchain.chains.query_constructor.schema import AttributeInfo
            
            docs = [
                Document(
                    page_content="作者A团队开发出基于深度学习的图像识别系统，在复杂场景下的识别准确率提升250%",
                    metadata={"year": 2025, "rating": 9.3, "genre": "AI", "author": "A"},
                ),
                Document(
                    page_content="物联网技术成功应用于智能农业监控，作者B主导的项目实现农作物产量提升20%",
                    metadata={"year": 2024, "rating": 9.5, "genre": "IoT", "author": "B"},
                )]
            
            
            # 元数据字段定义（指导LLM如何解析查询条件）   英文
            metadata_field_info = [
                AttributeInfo(
                    name="genre",
                    description="Technical domain of the article, options: ['AI', 'Blockchain', 'Cloud', 'Big Data']",
                    type="string",
                ),
                AttributeInfo(
                    name="year",
                    description="Publication year of the article",
                    type="integer",
                ),
                AttributeInfo(
                    name="author",
                    description="Author's name who signed the article",
                    type="string",
                ),
                AttributeInfo(
                    name="rating",
                    description="Technical value assessment score (1-10 scale)",
                    type="float"
                )
            ]
            ```

         2. 只要使用下面方法进行处理，代码会自动识别用户意图，先使用元数据字段进行检索

            ```python
            retriever = SelfQueryRetriever.from_llm(
                llm,
                vectorstore,
                document_content_description,
                metadata_field_info,
                # enable_limit 启用限制查询数量
                enable_limit=True
            )
            ```

            SelfQueryRetriever.from_llm解析步骤:

            1. ```shell
               用户的问题("2023年评分超过8分的机器学习论文")
               LLM 任务(会由底层源码自己实现)：
               识别用户意图中的显式条件（如“2023年”对应 year=2023）。
               提取隐式语义关键词（如“机器学习论文”作为向量搜索关键词）。
               将模糊表述转换为结构化操作符（如“超过8分” → {"$gt": 8}）。
               {
                   "query": "机器学习论文",
                   "filter": {"year": 2023, "rating": {"$gt": 8}}
               }
               ```

            2. ```
               元数据过滤，根据 filter 对向量数据库中的文档元数据进行筛选。(筛选出 year=2023 且 rating>8 的所有文档。)
               ```

            3. ```python
               语义搜索,在元数据过滤后的文档子集中，用 query 进行向量相似性搜索。
               ```

            4. ```python
               结果合并与排序,综合元数据匹配度（如完全匹配 year=2023）和语义相关性（向量得分），返回排序后的文档列表
               
               ```

         3. 测试
            ```python
            # print(retriever.invoke("作者B在2024年发布的文章"))
            # 限定查询的数量需要设置enable_limit=True
            print(retriever.invoke("我想了解一篇评分在9分以上的文章"))
            ```

   5. 混合检索

      1. 痛点

         1. 当用户的查询写的不准确，模棱两可时，比如接下来我们要演示的示例中，用户想问关于deepseek的先关评价，但是用户只输入了相关评价，这个时候向量相似性索引可能检索不到相关的文档

      2. 解决思路

         1. 将传统搜索算法（BM25）与向量相似性检索相结合，然后将索引结果融合，实现混合搜索
         2. 权重计算方式

      3. 代码

         1. 加载文档数据
            ```python
            # 加载文档
            loader = TextLoader("deepseek介绍.txt", encoding="utf-8")
            docs = loader.load()
            
            # 分割文档
            text_splitter = RecursiveCharacterTextSplitter(
                chunk_size=512,
                chunk_overlap=50,
            )
            split_docs = text_splitter.split_documents(docs)
            
            vectorstore = Chroma.from_documents(
                documents=split_docs, embedding=embeddings_model
            )
            ```

         2. 定义向量检索
            ```python
            # 向量检索
            vector_retriever = vectorstore.as_retriever(search_kwargs={"k": 3})
            vector_retriever_doc = vector_retriever.invoke(question)
            print("-------------------向量检索-------------------------")
            print(vector_retriever_doc)
            ```

         3. 定义BM35检索
            ```python
            # 关键词检索 BM25Retriever是一种经典的文本检索算法，广泛应用于搜索引擎和文档匹配任务,核心是通过统计词项频率和文档结构特征，计算查询与文档的相关性得分
            BM25_retriever = BM25Retriever.from_documents(split_docs, k=3)
            BM25Retriever_doc = BM25_retriever.invoke(question)
            print("-------------------BM25检索-------------------------")
            print(BM25Retriever_doc)
            ```

         4. 混合检索

            ```python
            retriever = EnsembleRetriever(retrievers=[BM25_retriever, vector_retriever], weights=[0.5, 0.5])
            retriever_doc = retriever.invoke(question)
            print("-------------------混合检索-------------------------")
            print(retriever_doc)
            ```

         5. 提示词模版

            ```python
            # 创建prompt模板
            template = """请根据下面给出的上下文来回答问题:
            {context}
            问题: {question}
            """
            ```

         6. 测试：

            ```python
            
            # 由模板生成prompt
            prompt = ChatPromptTemplate.from_template(template)
            
            # 创建chain
            chain1 = RunnableMap({
                "context": lambda x: retriever.invoke(x["question"]),
                "question": lambda x: x["question"]
            }) | prompt | llm | StrOutputParser()
            chain2 = RunnableMap({
                "context": lambda x: vector_retriever.invoke(x["question"]),
                "question": lambda x: x["question"]
            }) | prompt | llm | StrOutputParser()
            
            print("------------模型回复------------------------")
            print("------------向量检索+BM25[0.5, 0.5]------------------------")
            print(chain1.invoke({"question": question}))
            print("------------向量检索------------------------")
            print(chain2.invoke({"question": question}))
            ```

   6. 查询优化：

      1. 痛点

         1. 当用户没有正确写查询语句，或者大模型不能够正确理解用户语句的含义时，此时大模型生成的答案可能就不够完整和全面

      2. 解决思路
         Multi Query的基本思想是当用户输入语句时，我们让大模型基于用户的问题再生成多个查询语句，这些生成的查询语句是对用户查询语句的补偿，他们从不同的视角来补充用户的查询语句，然后每条查询依据都会从向量库中检索一批相关文档，最后所有的相关文档都会被喂给大模型，这样大模型就会生成比较完整和全面的答案，这样就避免因为查询语句的差异而导致结果不正确

         1. 利用大模型生成N个与原始查询相关的问题
         2. 将所有问题加上原始查询发送给检索系统
         3. 通过这种方法，可以从向量库中检索到更多文档

      3. 代码实现

         1. 分割文件
            ```python
            # 创建文档分割器，并分割文档
            text_splitter = RecursiveCharacterTextSplitter(chunk_size=600, chunk_overlap=100)
            splits = text_splitter.split_documents(docs)
            ```

         2. 创建向量库
            ```python
            # 创建向量数据库
            vectorstore = Chroma.from_documents(documents=splits,
                                            embedding=embeddings_model)
            ```

            

         3. 创建检索器
            ```python
            # 创建检索器
            retriever = vectorstore.as_retriever()
            ```

         4. 使用在MultiQueryRetriever方法查询问题答案
            ```python
            # 使用MultiQueryRetriever
            import logging
            # 打开日志
            # 将日志级别设置为 INFO（显示所有日志）langchain的默认日志级别是WARNING  可以把日志等级改为INFO 就会显示生成的问题
            logging.basicConfig(level=logging.INFO)
            
            # MultiQueryRetriever 对项创建时会有默认生成3个问题的提示词
            retrieval_from_llm = MultiQueryRetriever.from_llm(
                retriever=retriever,
                llm=llm,
            )
            
            unique_docs = retrieval_from_llm.invoke(input="天才AI少女是谁")
            print(unique_docs)
            print(len(unique_docs))
            
            
            print("--------------优化后-------------------")
            chain1 = RunnableMap({
                "context": lambda x: retrieval_from_llm.invoke(input=x["question"]),
                "question": lambda x: x["question"]
            }) | prompt | llm | StrOutputParser()
            
            res = chain1.invoke({"question": "天才AI少女是谁"})
            print(res)
            ```

2. 后索引 （查询到数据之后，优化搜索后的结果）

   1. 查询到结果后可以使用RRF（倒数排名融合）算法排序

      ```python
      # rrf 重排     1 / (rank + k)
      
      def reciprocal_rank_fusion(results: list[list], k=60):
          """互逆排序融合算法，用于合并多个排序文档列表
          Args:
              results: 包含多个排序文档列表的二维列表
              k: 融合公式中的平滑参数（默认60），值越小排名影响越大
          Returns:
              按融合分数降序排列的文档列表，每个元素为(文档对象, 分数)元组
          """
      
          # 初始化融合分数字典（key=序列化文档，value=累计分数）
          fused_scores = {}
      
          # 遍历每个检索结果列表（每个查询对应的结果）
          for docs in results:
              # 对当前结果列表中的文档进行遍历（rank从0开始计算）
              for rank, doc in enumerate(docs):
                  # 序列化文档对象为字符串（用于唯一标识）
                  doc_str = dumps(doc)
                  # 初始化文档得分（如果是首次出现）
                  if doc_str not in fused_scores:
                      fused_scores[doc_str] = 0
                  # 计算并累加RRF分数：1 / (当前排名 + k)
                  # 排名越靠前（rank值小）的文档获得的分数越高
                  fused_scores[doc_str] += 1 / (rank + k)
      
          # 按融合分数降序排序（分数越高排名越前）
          sorted_Data = sorted(fused_scores.items(), key=lambda x: x[1], reverse=True)
          # print(sorted_Data)
          reranked_results = [
              (loads(doc), score)  for doc, score in sorted_Data
          ]
      
          return reranked_results
      
      
      # 创建多重查询chain
      generate_queries = (
              prompt | llm | StrOutputParser() | (lambda x: x.split("\n"))
      )
      retriever = vectorstore.as_retriever()
      
      print('--------------问题融合后的内容-------------')
      original_query = "人工智能的应用"
      chain = generate_queries | retriever.map() | reciprocal_rank_fusion
      
      
      # 输入结果列表
      result_list = chain.invoke({"original_query": original_query})
      print(result_list)
      # 提取文档内容和对应分数
      for i in result_list:
          print(i[0].page_content, i[1])
      
      ```

   2. 计算逻辑
      ```python
      Question Rankings
      Question A: Doc1 Doc4 Doc3 Doc2
      Question B: Doc3 Doc1 Doc2 Doc4
      Question C: Doc4 Doc3 Doc1 Doc2
      Question D: Doc2 Doc1 Doc4 Doc3
      Rank Positions
      Doc1: 
      Question A rank: 0
      Question B rank: 1
      Question C rank: 2
      Question D rank: 1
      Doc2:
      Question A rank: 3
      Question B rank: 2
      Question C rank: 3
      Question D rank: 0
      Doc3:
      Question A rank: 2
      Question B rank: 0
      Question C rank: 1
      Question D rank: 3
      Doc4:
      Question A rank: 1
      Question B rank: 3
      Question C rank: 0
      Question D rank: 2
      Reciprocal Rank Fusion Calculation
      Using k = 60:
      Doc1
      Reciprocal Rank (Question A): 1 / (60 + 0) = 1 / 60
      Reciprocal Rank (Question B): 1 / (60 + 1) = 1 / 61
      Reciprocal Rank (Question C): 1 / (60 + 2) = 1 / 62
      Reciprocal Rank (Question D): 1 / (60 + 1) = 1 / 61
      RRF(Doc1): 1 / 60 + 1 / 61 + 1 / 62 + 1 / 61 ≈ 0.0656
      Doc2
      Reciprocal Rank (Question A): 1 / (60 + 3) = 1 / 63
      Reciprocal Rank (Question B): 1 / (60 + 2) = 1 / 62
      Reciprocal Rank (Question C): 1 / (60 + 3) = 1 / 63
      Reciprocal Rank (Question D): 1 / (60 + 0) = 1 / 60
      RRF(Doc2): 1 / 63 + 1 / 62 + 1 / 63 + 1 / 60 ≈ 0.0645
      Doc3
      Reciprocal Rank (Question A): 1 / (60 + 2) = 1 / 62
      Reciprocal Rank (Question B): 1 / (60 + 0) = 1 / 60
      Reciprocal Rank (Question C): 1 / (60 + 1) = 1 / 61
      Reciprocal Rank (Question D): 1 / (60 + 3) = 1 / 63
      RRF(Doc3): 1 / 62 + 1 / 60 + 1 / 61 + 1 / 63 ≈ 0.0651
      Doc4
      Reciprocal Rank (Question A): 1 / (60 + 1) = 1 / 61
      Reciprocal Rank (Question B): 1 / (60 + 3) = 1 / 63
      Reciprocal Rank (Question C): 1 / (60 + 0) = 1 / 60
      Reciprocal Rank (Question D): 1 / (60 + 2) = 1 / 62
      RRF(Doc4): 1 / 61 + 1 / 63 + 1 / 60 + 1 / 62 ≈ 0.0651
      ```

      
