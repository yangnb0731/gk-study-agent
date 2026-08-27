// SuperBizAgent 前端应用
class SuperBizAgentApp {
    constructor() {
        this.apiBaseUrl = 'http://localhost:9900/api';
        this.currentMode = 'quick'; // 'quick'、'stream' 或 'agent'
        this.currentQueryMode = this.loadQueryMode();
        this.sessionId = this.generateSessionId();
        this.isStreaming = false;
        this.pendingUploadType = 'document';
        this.currentChatHistory = []; // 当前对话的消息历史
        this.chatHistories = this.loadChatHistories(); // 所有历史对话
        this.uploadRecords = this.loadUploadRecordCache();
        this.isCurrentChatFromHistory = false; // 标记当前对话是否是从历史记录加载的
        this.currentPracticeSessionId = null;
        this.currentPracticeQuestions = [];
        this.currentPracticeAnswers = {};
        this.currentPracticeMessageElement = null;
        this.currentUserId = 1;
        this.activePracticeStorageKey = 'activePracticeSessionId';
        this.practiceSessionRecordsKey = 'practiceSessionRecords';
        this.questionSimilarityTopK = 10;
        this.questionSimilarityDisplayLimit = 3;
        this.questionSimilarityExpandLimit = 5;
        this.activeWorkspace = 'chat';
        this.workspaceMeta = {
            chat: ['智能问答', '结合个人资料库与历年真题，回答你的备考问题'],
            practice: ['AI 刷题', '生成同考点练习，提交后自动批改并沉淀学习数据'],
            knowledge: ['知识库', '管理讲义资料与结构化真题'],
            dashboard: ['学习看板', '聚焦最近 5 次练习，查看正确率与薄弱项']
        };
        this.studyPrompts = [
            {
                label: '行测拆题',
                prompt: '你现在是公考行测老师，请帮我拆解这道题的考点、陷阱和解题步骤，最后给出记忆口诀。'
            },
            {
                label: '申论框架',
                prompt: '请按申论阅卷视角，帮我整理这段材料的核心观点、分论点和可直接使用的作答框架。'
            },
            {
                label: '面试追问',
                prompt: '请模拟公务员面试考官的追问方式，继续问我这道题，并给出一版高分回答思路。'
            },
            {
                label: '政策解读',
                prompt: '请用公考备考的方式，把这段政策或时政热点讲清楚，并总结成适合背诵的要点。'
            }
        ];
        
        this.initializeElements();
        this.bindEvents();
        this.updateUI();
        this.initMarkdown();
        this.switchWorkspace('chat', false);
        this.checkAndSetCentered();
        this.renderChatHistory();
        this.refreshChatHistoriesFromServer();
        this.renderStudyPrompts();
        this.renderUploadRecords(this.uploadRecords);
        this.refreshUploadRecords();
        this.restoreActivePracticeSession();
        this.refreshIcons();
    }

    // 初始化Markdown配置
    initMarkdown() {
        // 等待 marked 库加载完成
        const checkMarked = () => {
            if (typeof marked !== 'undefined') {
                try {
                    // 配置marked选项
                    marked.setOptions({
                        breaks: true,  // 支持GFM换行
                        gfm: true,     // 启用GitHub风格的Markdown
                        headerIds: false,
                        mangle: false
                    });

                    // 配置代码高亮
                    if (typeof hljs !== 'undefined') {
                        marked.setOptions({
                            highlight: function(code, lang) {
                                if (lang && hljs.getLanguage(lang)) {
                                    try {
                                        return hljs.highlight(code, { language: lang }).value;
                                    } catch (err) {
                                        console.error('代码高亮失败:', err);
                                    }
                                }
                                return code;
                            }
                        });
                    }
                    console.log('Markdown 渲染库初始化成功');
                } catch (e) {
                    console.error('Markdown 配置失败:', e);
                }
            } else {
                // 如果 marked 还没加载，等待一段时间后重试
                setTimeout(checkMarked, 100);
            }
        };
        checkMarked();
    }

    // 安全地渲染 Markdown
    renderMarkdown(content) {
        if (!content) return '';
        
        // 检查 marked 是否可用
        if (typeof marked === 'undefined') {
            console.warn('marked 库未加载，使用纯文本显示');
            return this.escapeHtml(content);
        }
        
        try {
            const html = marked.parse(content);
            if (typeof DOMPurify !== 'undefined') {
                return DOMPurify.sanitize(html, {
                    USE_PROFILES: { html: true },
                    FORBID_ATTR: ['style']
                });
            }
            console.warn('DOMPurify 未加载，使用纯文本显示 Markdown');
            return this.escapeHtml(content).replace(/\n/g, '<br>');
        } catch (e) {
            console.error('Markdown 渲染失败:', e);
            return this.escapeHtml(content);
        }
    }

    // 高亮代码块
    highlightCodeBlocks(container) {
        if (typeof hljs !== 'undefined' && container) {
            try {
                container.querySelectorAll('pre code').forEach((block) => {
                    if (!block.classList.contains('hljs')) {
                        hljs.highlightElement(block);
                    }
                });
            } catch (e) {
                console.error('代码高亮失败:', e);
            }
        }
    }

    // 初始化DOM元素
    initializeElements() {
        // 侧边栏元素
        this.sidebar = document.querySelector('.sidebar');
        this.newChatBtn = document.getElementById('newChatBtn');
        this.dashboardBtn = document.getElementById('dashboardBtn');
        this.topNewChatBtn = document.getElementById('topNewChatBtn');
        this.mobileMenuBtn = document.getElementById('mobileMenuBtn');
        this.sidebarCloseBtn = document.getElementById('sidebarCloseBtn');
        this.sidebarMask = document.getElementById('sidebarMask');
        this.workspaceTitle = document.getElementById('workspaceTitle');
        this.workspaceSubtitle = document.getElementById('workspaceSubtitle');
        this.workspaceViews = document.querySelectorAll('.workspace-view');
        this.workspaceNavItems = document.querySelectorAll('[data-workspace]');
        this.refreshHistoryBtn = document.getElementById('refreshHistoryBtn');
        
        // 输入区域元素
        this.messageInput = document.getElementById('messageInput');
        this.sendButton = document.getElementById('sendButton');
        this.toolsBtn = document.getElementById('toolsBtn');
        this.toolsMenu = document.getElementById('toolsMenu');
        this.uploadFileItem = document.getElementById('uploadFileItem');
        this.importQuestionItem = document.getElementById('importQuestionItem');
        this.aiPracticeItem = document.getElementById('aiPracticeItem');
        this.queryConceptBtn = document.getElementById('queryConceptBtn');
        this.queryQuestionBtn = document.getElementById('queryQuestionBtn');
        this.modeSelectorBtn = document.getElementById('modeSelectorBtn');
        this.modeDropdown = document.getElementById('modeDropdown');
        this.currentModeText = document.getElementById('currentModeText');
        this.uploadRecordList = document.getElementById('uploadRecordList');
        this.refreshUploadRecordsBtn = document.getElementById('refreshUploadRecordsBtn');
        this.knowledgeUploadDocumentBtn = document.getElementById('knowledgeUploadDocumentBtn');
        this.knowledgeImportQuestionBtn = document.getElementById('knowledgeImportQuestionBtn');
        this.uploadRecordSummary = document.getElementById('uploadRecordSummary');
        this.questionBankList = document.getElementById('questionBankList');
        this.questionYearFilter = document.getElementById('questionYearFilter');
        this.questionSubjectFilter = document.getElementById('questionSubjectFilter');
        this.questionTypeFilter = document.getElementById('questionTypeFilter');
        this.questionTagFilter = document.getElementById('questionTagFilter');
        this.searchQuestionBankBtn = document.getElementById('searchQuestionBankBtn');
        this.fileInput = document.getElementById('fileInput');
        this.starterPrompts = document.getElementById('starterPrompts');
        
        // 聊天区域元素
        this.chatMessages = document.getElementById('chatMessages');
        this.chatContainer = document.querySelector('.chat-container');
        this.chatScrollRegion = document.querySelector('.chat-scroll-region');
        this.welcomeGreeting = document.getElementById('welcomeGreeting');
        this.chatHistoryList = document.getElementById('chatHistoryList');
        this.practiceSourceInput = document.getElementById('practiceSourceInput');
        this.generatePracticeBtn = document.getElementById('generatePracticeBtn');
        this.useLatestQuestionBtn = document.getElementById('useLatestQuestionBtn');
        this.practiceContent = document.getElementById('practiceContent');
        this.practiceDraftDot = document.getElementById('practiceDraftDot');
        this.dashboardContent = document.getElementById('dashboardContent');
        this.refreshDashboardBtn = document.getElementById('refreshDashboardBtn');
        this.uploadOverlay = document.getElementById('uploadOverlay');
        this.uploadOverlayFileName = document.getElementById('uploadOverlayFileName');
        
        // 初始化时检查是否需要居中
        this.checkAndSetCentered();
    }

    // 绑定事件监听器
    bindEvents() {
        // 新建学习会话
        if (this.newChatBtn) {
            this.newChatBtn.addEventListener('click', () => this.newChat());
        }

        this.workspaceNavItems.forEach((item) => {
            item.addEventListener('click', () => this.switchWorkspace(item.dataset.workspace));
        });

        if (this.topNewChatBtn) {
            this.topNewChatBtn.addEventListener('click', () => this.newChat());
        }

        if (this.mobileMenuBtn) {
            this.mobileMenuBtn.addEventListener('click', () => document.body.classList.add('sidebar-open'));
        }

        [this.sidebarCloseBtn, this.sidebarMask].forEach((element) => {
            if (element) {
                element.addEventListener('click', () => this.closeMobileSidebar());
            }
        });

        if (this.refreshHistoryBtn) {
            this.refreshHistoryBtn.addEventListener('click', () => this.refreshChatHistoriesFromServer());
        }
        
        // 模式选择下拉菜单
        if (this.modeSelectorBtn) {
            this.modeSelectorBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                this.toggleModeDropdown();
            });
        }
        
        // 下拉菜单项点击
        const dropdownItems = document.querySelectorAll('.dropdown-item');
        dropdownItems.forEach(item => {
            item.addEventListener('click', (e) => {
                const mode = item.getAttribute('data-mode');
                this.selectMode(mode);
                this.closeModeDropdown();
            });
        });
        
        // 点击外部关闭下拉菜单
        document.addEventListener('click', (e) => {
            if (!this.modeSelectorBtn.contains(e.target) && 
                !this.modeDropdown.contains(e.target)) {
                this.closeModeDropdown();
            }
        });
        
        // 发送消息
        if (this.sendButton) {
            this.sendButton.addEventListener('click', () => this.sendMessage());
        }

        if (this.queryConceptBtn) {
            this.queryConceptBtn.addEventListener('click', () => this.selectQueryMode('concept'));
        }

        if (this.queryQuestionBtn) {
            this.queryQuestionBtn.addEventListener('click', () => this.selectQueryMode('question'));
        }

        if (this.messageInput) {
            this.messageInput.addEventListener('keypress', (e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault();
                    this.sendMessage();
                }
            });
        }
        
        // 工具按钮和菜单
        if (this.toolsBtn) {
            this.toolsBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                this.toggleToolsMenu();
            });
        }
        
        // 工具菜单项点击事件
        if (this.uploadFileItem) {
            this.uploadFileItem.addEventListener('click', () => {
                this.pendingUploadType = 'document';
                if (this.fileInput) {
                    this.fileInput.click();
                }
                this.closeToolsMenu();
            });
        }

        if (this.refreshUploadRecordsBtn) {
            this.refreshUploadRecordsBtn.addEventListener('click', () => this.refreshUploadRecords(true));
        }

        if (this.knowledgeUploadDocumentBtn) {
            this.knowledgeUploadDocumentBtn.addEventListener('click', () => {
                this.pendingUploadType = 'document';
                this.fileInput?.click();
            });
        }

        if (this.knowledgeImportQuestionBtn) {
            this.knowledgeImportQuestionBtn.addEventListener('click', () => {
                this.pendingUploadType = 'question';
                this.fileInput?.click();
            });
        }

        if (this.searchQuestionBankBtn) {
            this.searchQuestionBankBtn.addEventListener('click', () => this.loadQuestionBank());
        }

        if (this.generatePracticeBtn) {
            this.generatePracticeBtn.addEventListener('click', () => this.startAiPractice());
        }

        if (this.useLatestQuestionBtn) {
            this.useLatestQuestionBtn.addEventListener('click', () => this.fillLatestQuestionForPractice());
        }

        if (this.refreshDashboardBtn) {
            this.refreshDashboardBtn.addEventListener('click', () => this.showLearningDashboard(true));
        }

        if (this.importQuestionItem) {
            this.importQuestionItem.addEventListener('click', () => {
                this.pendingUploadType = 'question';
                if (this.fileInput) {
                    this.fileInput.click();
                }
                this.closeToolsMenu();
            });
        }

        if (this.aiPracticeItem) {
            this.aiPracticeItem.addEventListener('click', () => {
                this.closeToolsMenu();
                const chatSource = this.messageInput?.value.trim() || this.getLatestUserQuestion();
                if (chatSource && this.practiceSourceInput) {
                    this.practiceSourceInput.value = chatSource;
                }
                this.startAiPractice();
            });
        }
        
        // 点击外部关闭工具菜单
        document.addEventListener('click', (e) => {
            if (this.toolsBtn && this.toolsMenu && 
                !this.toolsBtn.contains(e.target) && 
                !this.toolsMenu.contains(e.target)) {
                this.closeToolsMenu();
            }
        });
        
        if (this.fileInput) {
            this.fileInput.addEventListener('change', (e) => this.handleFileSelect(e));
        }

        if (this.messageInput) {
            this.messageInput.addEventListener('input', () => this.resizeComposer());
        }
    }

    switchWorkspace(workspace, loadData = true) {
        if (!this.workspaceMeta[workspace]) {
            return;
        }

        this.activeWorkspace = workspace;
        this.workspaceViews.forEach((view) => {
            view.classList.toggle('active', view.dataset.view === workspace);
        });
        this.workspaceNavItems.forEach((item) => {
            item.classList.toggle('active', item.dataset.workspace === workspace);
        });

        const meta = this.workspaceMeta[workspace];
        if (this.workspaceTitle) this.workspaceTitle.textContent = meta[0];
        if (this.workspaceSubtitle) this.workspaceSubtitle.textContent = meta[1];

        this.closeMobileSidebar();
        if (workspace === 'dashboard' && loadData) {
            this.showLearningDashboard();
        } else if (workspace === 'knowledge' && loadData) {
            this.refreshUploadRecords();
            this.loadQuestionBank();
        } else if (workspace === 'chat') {
            requestAnimationFrame(() => this.scrollToBottom());
        }
        this.refreshIcons();
    }

    closeMobileSidebar() {
        document.body.classList.remove('sidebar-open');
    }

    refreshIcons() {
        if (window.lucide && typeof window.lucide.createIcons === 'function') {
            window.lucide.createIcons({ attrs: { 'aria-hidden': 'true' } });
        }
    }

    resizeComposer() {
        if (!this.messageInput) return;
        this.messageInput.style.height = 'auto';
        this.messageInput.style.height = `${Math.min(this.messageInput.scrollHeight, 160)}px`;
    }

    fillLatestQuestionForPractice() {
        const latest = this.getLatestUserQuestion();
        if (!latest) {
            this.showNotification('最近对话里还没有可用题目', 'warning');
            return;
        }
        if (this.practiceSourceInput) {
            this.practiceSourceInput.value = latest;
            this.practiceSourceInput.focus();
        }
    }

    getLatestUserQuestion() {
        for (let i = this.currentChatHistory.length - 1; i >= 0; i--) {
            const msg = this.currentChatHistory[i];
            if (msg && msg.type === 'user' && msg.content) {
                return msg.content.trim();
            }
        }
        return '';
    }

    // 渲染学习场景快捷入口
    renderStudyPrompts() {
        const renderInto = (container) => {
            if (!container) {
                return;
            }

            container.innerHTML = '';

            this.studyPrompts.forEach((item) => {
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'study-prompt';
                button.textContent = item.label;
                button.dataset.studyPrompt = item.prompt;
                button.addEventListener('click', () => this.useStudyPrompt(item.prompt));
                container.appendChild(button);
            });
        };

        renderInto(this.starterPrompts);
    }

    // 填充学习提示语到输入框
    useStudyPrompt(prompt) {
        if (!this.messageInput) {
            return;
        }

        this.switchWorkspace('chat');
        this.messageInput.value = prompt;
        this.resizeComposer();
        this.messageInput.focus();
        const length = prompt.length;
        this.messageInput.setSelectionRange(length, length);
    }

    // 切换工具菜单显示/隐藏
    toggleToolsMenu() {
        if (this.toolsMenu && this.toolsBtn) {
            const wrapper = this.toolsBtn.closest('.tools-btn-wrapper');
            if (wrapper) {
                wrapper.classList.toggle('active');
            }
        }
    }

    // 关闭工具菜单
    closeToolsMenu() {
        if (this.toolsMenu && this.toolsBtn) {
            const wrapper = this.toolsBtn.closest('.tools-btn-wrapper');
            if (wrapper) {
                wrapper.classList.remove('active');
            }
        }
    }

    // 新建学习会话
    newChat() {
        if (this.isStreaming) {
            this.showNotification('请等待当前学习会话完成后再新建', 'warning');
            return;
        }
        
        // 如果当前有对话内容，且不是从历史记录加载的，才保存为新的历史对话
        // 如果是从历史记录加载的，只需要更新该历史记录
        if (this.currentChatHistory.length > 0) {
            if (this.isCurrentChatFromHistory) {
                // 当前对话是从历史记录加载的，更新该历史记录
                this.updateCurrentChatHistory();
            } else {
                // 当前对话是新对话，保存为新的历史对话
                this.saveCurrentChat();
            }
        }
        
        // 停止所有进行中的操作
        this.isStreaming = false;
        
        // 清空输入框
        if (this.messageInput) {
            this.messageInput.value = '';
        }
        
        // 清空当前对话历史
        this.currentChatHistory = [];
        
        // 重置标记
        this.isCurrentChatFromHistory = false;
        
        // 清空聊天记录
        if (this.chatMessages) {
            this.chatMessages.innerHTML = '';
        }
        
        // 生成新的会话ID
        this.sessionId = this.generateSessionId();
        
        // 重置模式为即时
        this.currentMode = 'quick';
        this.updateUI();
        
        // 重新设置居中样式（确保对话框居中显示）
        this.checkAndSetCentered();
        
        // 确保容器有过渡动画
        if (this.chatContainer) {
            this.chatContainer.style.transition = 'all 0.5s ease';
        }
        
        // 更新历史对话列表
        this.renderChatHistory();
        this.switchWorkspace('chat');
        this.resizeComposer();
    }
    
    // 保存当前对话到历史记录（新建）
    saveCurrentChat() {
        if (this.currentChatHistory.length === 0) {
            return;
        }
        
        // 检查是否已存在相同ID的历史记录
        const existingIndex = this.chatHistories.findIndex(h => h.id === this.sessionId);
        if (existingIndex !== -1) {
            // 如果已存在，更新而不是新建
            this.updateCurrentChatHistory();
            return;
        }
        
        // 获取对话标题（使用第一条用户消息的前30个字符）
        const firstUserMessage = this.currentChatHistory.find(msg => msg.type === 'user');
        const title = firstUserMessage ? 
            (firstUserMessage.content.substring(0, 30) + (firstUserMessage.content.length > 30 ? '...' : '')) : 
            '新对话';
        
        const chatHistory = {
            id: this.sessionId,
            title: title,
            messages: [...this.currentChatHistory],
            createdAt: new Date().toISOString(),
            updatedAt: new Date().toISOString()
        };
        
        // 添加到历史记录列表的开头
        this.chatHistories.unshift(chatHistory);
        
        // 限制历史记录数量（最多保存50条）
        if (this.chatHistories.length > 50) {
            this.chatHistories = this.chatHistories.slice(0, 50);
        }
        
        // 保存到localStorage
        this.saveChatHistories();
    }
    
    // 更新当前对话的历史记录
    updateCurrentChatHistory() {
        if (this.currentChatHistory.length === 0) {
            return;
        }
        
        const existingIndex = this.chatHistories.findIndex(h => h.id === this.sessionId);
        if (existingIndex === -1) {
            // 如果不存在，调用保存方法
            this.saveCurrentChat();
            return;
        }
        
        // 更新现有的历史记录
        const history = this.chatHistories[existingIndex];
        history.messages = [...this.currentChatHistory];
        history.updatedAt = new Date().toISOString();
        
        // 如果标题需要更新（第一条消息改变了）
        const firstUserMessage = this.currentChatHistory.find(msg => msg.type === 'user');
        if (firstUserMessage) {
            const newTitle = firstUserMessage.content.substring(0, 30) + (firstUserMessage.content.length > 30 ? '...' : '');
            if (history.title !== newTitle) {
                history.title = newTitle;
            }
        }
        
        // 保存到localStorage
        this.saveChatHistories();
    }
    
    // 加载历史对话列表
    loadChatHistories() {
        try {
            const stored = localStorage.getItem('chatHistories');
            return stored ? JSON.parse(stored) : [];
        } catch (e) {
            console.error('加载历史对话失败:', e);
            return [];
        }
    }
    
    // 保存历史对话列表到localStorage
    saveChatHistories() {
        try {
            localStorage.setItem('chatHistories', JSON.stringify(this.chatHistories));
        } catch (e) {
            console.error('保存历史对话失败:', e);
        }
    }

    async refreshChatHistoriesFromServer() {
        try {
            const response = await fetch(`${this.apiBaseUrl}/chat/histories?userId=${encodeURIComponent(this.currentUserId)}&limit=50`, {
                method: 'GET'
            });
            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            if (!(data.code === 200 || data.message === 'success') || !Array.isArray(data.data)) {
                return;
            }

            this.mergeServerChatHistories(data.data);
            this.saveChatHistories();
            this.renderChatHistory();
        } catch (error) {
            console.warn('加载 Redis 聊天历史失败:', error);
        }
    }

    mergeServerChatHistories(serverHistories) {
        const byId = new Map();
        this.chatHistories.forEach((history) => {
            if (history && history.id) {
                byId.set(String(history.id), history);
            }
        });

        serverHistories.forEach((history) => {
            const normalized = this.normalizeServerChatHistory(history);
            if (!normalized || !normalized.id) {
                return;
            }
            byId.set(String(normalized.id), normalized);
        });

        this.chatHistories = Array.from(byId.values())
            .sort((a, b) => new Date(b.updatedAt || b.createdAt || 0) - new Date(a.updatedAt || a.createdAt || 0))
            .slice(0, 50);
    }

    normalizeServerChatHistory(history) {
        if (!history || !history.id || !Array.isArray(history.messages) || history.messages.length === 0) {
            return null;
        }

        const messages = history.messages
            .filter((msg) => msg && msg.content)
            .map((msg) => ({
                type: msg.type === 'assistant' ? 'assistant' : 'user',
                content: msg.content
            }));
        if (messages.length === 0) {
            return null;
        }

        return {
            id: String(history.id),
            title: history.title || this.buildChatHistoryTitle(messages),
            messages: messages,
            createdAt: this.toIsoTime(history.createdAt),
            updatedAt: this.toIsoTime(history.updatedAt || history.createdAt)
        };
    }

    buildChatHistoryTitle(messages) {
        const firstUserMessage = messages.find(msg => msg.type === 'user');
        if (!firstUserMessage || !firstUserMessage.content) {
            return '历史对话';
        }
        return firstUserMessage.content.substring(0, 30) + (firstUserMessage.content.length > 30 ? '...' : '');
    }

    toIsoTime(value) {
        if (!value) {
            return new Date().toISOString();
        }
        if (typeof value === 'number') {
            return new Date(value).toISOString();
        }
        return value;
    }
    
    // 渲染历史对话列表
    renderChatHistory() {
        if (!this.chatHistoryList) {
            return;
        }
        
        this.chatHistoryList.innerHTML = '';
        
        if (this.chatHistories.length === 0) {
            this.chatHistoryList.innerHTML = '<div class="history-empty">对话记录会保留 3 天</div>';
            return;
        }
        
        this.chatHistories.forEach((history, index) => {
            const historyItem = document.createElement('div');
            historyItem.className = 'history-item';
            historyItem.dataset.historyId = history.id;
            
            historyItem.innerHTML = `
                <div class="history-item-content">
                    <span class="history-item-title">${this.escapeHtml(history.title)}</span>
                </div>
                <button class="history-item-delete" data-history-id="${history.id}" title="删除">
                    <svg viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                        <path d="M18 6L6 18M6 6L18 18" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
                    </svg>
                </button>
            `;
            
            // 点击历史项加载对话
            historyItem.addEventListener('click', (e) => {
                if (!e.target.closest('.history-item-delete')) {
                    this.loadChatHistory(history.id);
                }
            });
            
            // 删除历史对话
            const deleteBtn = historyItem.querySelector('.history-item-delete');
            deleteBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                this.deleteChatHistory(history.id);
            });
            
            this.chatHistoryList.appendChild(historyItem);
        });
    }
    
    // 加载历史对话
    loadChatHistory(historyId) {
        const history = this.chatHistories.find(h => h.id === historyId);
        if (!history) {
            return;
        }
        
        // 如果当前有对话内容，且不是同一个对话，先保存
        if (this.currentChatHistory.length > 0 && this.sessionId !== historyId) {
            if (this.isCurrentChatFromHistory) {
                // 如果当前对话也是从历史记录加载的，更新它
                this.updateCurrentChatHistory();
            } else {
                // 如果当前对话是新对话，保存为新历史
                this.saveCurrentChat();
            }
        }
        
        // 加载历史对话
        this.sessionId = history.id;
        this.currentChatHistory = [...history.messages];
        this.isCurrentChatFromHistory = true; // 标记为从历史记录加载
        this.switchWorkspace('chat');
        
        // 清空并重新渲染消息
        if (this.chatMessages) {
            this.chatMessages.innerHTML = '';
            history.messages.forEach(msg => {
                this.addMessage(msg.type, msg.content, false, false); // false表示不是流式，false表示不保存到历史（因为已经存在）
            });
        }
        
        // 更新UI
        this.checkAndSetCentered();
        this.renderChatHistory();
    }
    
    // 删除历史对话
    deleteChatHistory(historyId) {
        this.chatHistories = this.chatHistories.filter(h => h.id !== historyId);
        this.saveChatHistories();
        this.renderChatHistory();
        this.deleteChatHistoryFromServer(historyId);
        
        // 如果删除的是当前对话，清空当前对话
        if (this.sessionId === historyId) {
            this.currentChatHistory = [];
            if (this.chatMessages) {
                this.chatMessages.innerHTML = '';
            }
            this.sessionId = this.generateSessionId();
            this.checkAndSetCentered();
        }
    }

    async deleteChatHistoryFromServer(historyId) {
        if (!historyId) {
            return;
        }
        try {
            await fetch(`${this.apiBaseUrl}/chat/clear`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({
                    Id: historyId
                })
            });
        } catch (error) {
            console.warn('删除 Redis 聊天历史失败:', error);
        }
    }

    // 切换模式下拉菜单
    toggleModeDropdown() {
        if (this.modeSelectorBtn && this.modeDropdown) {
            const wrapper = this.modeSelectorBtn.closest('.mode-selector-wrapper');
            if (wrapper) {
                wrapper.classList.toggle('active');
            }
        }
    }

    // 关闭模式下拉菜单
    closeModeDropdown() {
        if (this.modeSelectorBtn && this.modeDropdown) {
            const wrapper = this.modeSelectorBtn.closest('.mode-selector-wrapper');
            if (wrapper) {
                wrapper.classList.remove('active');
            }
        }
    }

    // 选择模式
    selectMode(mode) {
        if (this.isStreaming) {
            this.showNotification('请等待当前对话完成后再切换模式', 'warning');
            return;
        }
        
        this.currentMode = mode;
        this.updateUI();
        
        const modeNames = {
            'quick': '即时',
            'stream': '流式',
            'agent': 'Agent'
        };
        
        this.showNotification(`已切换到${modeNames[mode]}模式`, 'info');
    }

    // 选择问题类型
    selectQueryMode(mode) {
        if (this.isStreaming) {
            this.showNotification('请等待当前对话完成后再切换问题类型', 'warning');
            return;
        }

        if (mode !== 'concept' && mode !== 'question') {
            return;
        }

        this.currentQueryMode = mode;
        this.saveQueryMode();
        this.updateUI();

        const modeNames = {
            'concept': '概念',
            'question': '题目'
        };

        this.showNotification(`已切换到${modeNames[mode]}模式`, 'info');
    }

    // 更新UI
    updateUI() {
        // 更新模式选择器显示
        if (this.currentModeText) {
            const modeNames = {
                'quick': '即时',
                'stream': '流式',
                'agent': 'Agent'
            };
            this.currentModeText.textContent = modeNames[this.currentMode] || '即时';
        }

        if (this.queryConceptBtn && this.queryQuestionBtn) {
            this.queryConceptBtn.classList.toggle('active', this.currentQueryMode === 'concept');
            this.queryQuestionBtn.classList.toggle('active', this.currentQueryMode === 'question');
        }
        
        // 更新下拉菜单选中状态
        const dropdownItems = document.querySelectorAll('.dropdown-item');
        dropdownItems.forEach(item => {
            const mode = item.getAttribute('data-mode');
            if (mode === this.currentMode) {
                item.classList.add('active');
            } else {
                item.classList.remove('active');
            }
        });
        
        // 更新发送按钮状态
        if (this.sendButton) {
            this.sendButton.disabled = this.isStreaming;
        }

        if (this.dashboardBtn) {
            this.dashboardBtn.disabled = this.isStreaming;
        }

        if (this.generatePracticeBtn) {
            this.generatePracticeBtn.disabled = this.isStreaming;
        }
        
        // 更新输入框状态
        if (this.messageInput) {
            this.messageInput.disabled = this.isStreaming;
            this.messageInput.placeholder = this.currentQueryMode === 'question'
                ? '输入题目、材料或备考问题'
                : '输入概念、定义或考点';
        }
    }

    loadQueryMode() {
        try {
            const stored = localStorage.getItem('currentQueryMode');
            return stored === 'question' ? 'question' : 'concept';
        } catch (e) {
            console.error('加载问题类型失败:', e);
            return 'concept';
        }
    }

    saveQueryMode() {
        try {
            localStorage.setItem('currentQueryMode', this.currentQueryMode);
        } catch (e) {
            console.error('保存问题类型失败:', e);
        }
    }

    loadUploadRecordCache() {
        try {
            const stored = localStorage.getItem('uploadRecords');
            return stored ? JSON.parse(stored) : [];
        } catch (e) {
            console.error('加载上传记录失败:', e);
            return [];
        }
    }

    saveUploadRecordCache(records) {
        try {
            localStorage.setItem('uploadRecords', JSON.stringify(records || []));
        } catch (e) {
            console.error('保存上传记录失败:', e);
        }
    }

    renderUploadRecords(records) {
        if (!this.uploadRecordList) {
            return;
        }

        this.uploadRecordList.innerHTML = '';
        const list = Array.isArray(records) ? records : [];
        if (this.uploadRecordSummary) {
            const documentCount = list.filter((item) => item.fileType !== 'question').length;
            const questionCount = list.filter((item) => item.fileType === 'question').length;
            this.uploadRecordSummary.textContent = `共 ${list.length} 个文件 · 资料 ${documentCount} · 题库文件 ${questionCount}`;
        }
        if (list.length === 0) {
            const empty = document.createElement('div');
            empty.className = 'upload-record-item';
            empty.innerHTML = '<div class="upload-record-name">暂无已上传内容</div><div class="upload-record-meta"><span>通过上方入口导入后会显示在这里</span></div>';
            this.uploadRecordList.appendChild(empty);
            return;
        }

        list.forEach((record) => {
            const item = document.createElement('div');
            item.className = 'upload-record-item';
            const label = record.fileType === 'question' ? '题库' : '资料';
            const sizeText = this.formatFileSize(record.fileSize || 0);
            const timeText = this.formatRecordTime(record.lastModifiedAt);
            item.innerHTML = `
                <div class="upload-record-name">${this.escapeHtml(record.fileName || record.relativePath || '未命名文件')}</div>
                <div class="upload-record-meta">
                    <span>${this.escapeHtml(record.relativePath || '')}</span>
                    <span class="upload-record-badge">${label}</span>
                </div>
                <div class="upload-record-meta">
                    <span>${sizeText}</span>
                    <span>${timeText}</span>
                </div>
            `;
            this.uploadRecordList.appendChild(item);
        });
        this.refreshIcons();
    }

    formatRecordTime(timestamp) {
        if (!timestamp) {
            return '';
        }
        const date = new Date(timestamp);
        if (Number.isNaN(date.getTime())) {
            return '';
        }
        const year = date.getFullYear();
        const month = String(date.getMonth() + 1).padStart(2, '0');
        const day = String(date.getDate()).padStart(2, '0');
        const hours = String(date.getHours()).padStart(2, '0');
        const minutes = String(date.getMinutes()).padStart(2, '0');
        return `${year}-${month}-${day} ${hours}:${minutes}`;
    }

    async refreshUploadRecords(showToast = false) {
        try {
            const response = await fetch(`${this.apiBaseUrl}/upload/records`, {
                method: 'GET'
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            if (data && (data.code === 200 || data.message === 'success')) {
                const records = Array.isArray(data.data) ? data.data : [];
                this.uploadRecords = records;
                this.saveUploadRecordCache(records);
                this.renderUploadRecords(records);
                if (showToast) {
                    this.showNotification('资料库已刷新', 'info');
                }
            }
        } catch (error) {
            console.error('刷新上传记录失败:', error);
            this.renderUploadRecords(this.uploadRecords);
            if (showToast) {
                this.showNotification('刷新资料库失败，已显示本地缓存', 'warning');
            }
        }
    }

    async loadQuestionBank() {
        if (!this.questionBankList) return;

        this.questionBankList.innerHTML = '<div class="empty-state inline"><p>正在查询真题库...</p></div>';
        const params = new URLSearchParams({ sourceType: 'real_exam', limit: '20' });
        const filters = [
            ['year', this.questionYearFilter?.value.trim()],
            ['subject', this.questionSubjectFilter?.value.trim()],
            ['questionType', this.questionTypeFilter?.value.trim()],
            ['questionTag', this.questionTagFilter?.value.trim()]
        ];
        filters.forEach(([key, value]) => {
            if (value) params.set(key, value);
        });

        try {
            const response = await fetch(`${this.apiBaseUrl}/questions?${params.toString()}`);
            if (!response.ok) throw new Error(`HTTP错误: ${response.status}`);
            const data = await response.json();
            if (!(data.code === 200 || data.message === 'success')) {
                throw new Error(data.message || '题库查询失败');
            }
            this.renderQuestionBank(Array.isArray(data.data) ? data.data : []);
        } catch (error) {
            console.error('查询真题库失败:', error);
            this.questionBankList.innerHTML = `<div class="empty-state inline"><p>${this.escapeHtml(error.message || '查询失败')}</p></div>`;
        }
    }

    renderQuestionBank(items) {
        if (!this.questionBankList) return;
        if (!items.length) {
            this.questionBankList.innerHTML = '<div class="empty-state inline"><p>没有找到符合条件的已上传真题</p></div>';
            return;
        }

        this.questionBankList.innerHTML = items.map((item, index) => {
            const meta = [item.year, item.subject, item.questionType, item.questionTag].filter(Boolean);
            return `
                <article class="bank-question-item">
                    <div>
                        <div class="bank-question-stem">${index + 1}. ${this.escapeHtml(item.stem || '（无题干）')}</div>
                        <div class="bank-question-meta">${meta.map((part) => `<span>${this.escapeHtml(String(part))}</span>`).join('<span>·</span>')}</div>
                    </div>
                    <button class="question-explain-btn bank-question-action" type="button" data-bank-explain="${this.escapeHtml(String(item.questionId || ''))}">查看详解</button>
                </article>
            `;
        }).join('');

        this.questionBankList.querySelectorAll('[data-bank-explain]').forEach((button) => {
            button.addEventListener('click', () => this.explainQuestion(button.dataset.bankExplain));
        });
    }

    async showLearningDashboard(forceRefresh = false) {
        if (this.isStreaming) {
            this.showNotification('请等待当前操作完成后再查看看板', 'warning');
            return;
        }

        if (!this.dashboardContent) return;
        this.dashboardContent.innerHTML = '<div class="empty-state compact"><div class="empty-icon"><span class="loading-spinner-icon">◌</span></div><h3>正在加载学习数据</h3><p>正在汇总最近 5 次练习</p></div>';
        try {
            if (forceRefresh) {
                await fetch(`${this.apiBaseUrl}/profile/refresh?userId=${encodeURIComponent(this.currentUserId)}`, { method: 'POST' });
            }
            const response = await fetch(`${this.apiBaseUrl}/dashboard?userId=${encodeURIComponent(this.currentUserId)}`, {
                method: 'GET'
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            if (!(data.code === 200 || data.message === 'success')) {
                throw new Error(data.message || '看板加载失败');
            }

            this.renderLearningDashboard(data.data || {});
        } catch (error) {
            console.error('加载学习看板失败:', error);
            this.dashboardContent.innerHTML = `<div class="empty-state compact"><h3>学习看板加载失败</h3><p>${this.escapeHtml(error.message)}</p></div>`;
        }
    }

    renderLearningDashboard(payload) {
        if (!this.dashboardContent) return;

        const profile = payload.profile || {};
        const trendItems = Array.isArray(payload.accuracyTrend) ? payload.accuracyTrend : [];
        const subjectRank = Array.isArray(payload.wrongSubjectRank) ? payload.wrongSubjectRank : [];
        const questionTypeRank = Array.isArray(payload.wrongQuestionTypeRank) ? payload.wrongQuestionTypeRank : [];
        const recentSessions = Array.isArray(payload.recentSessions) ? payload.recentSessions : [];
        const recommendations = Array.isArray(payload.recommendations) ? payload.recommendations : [];

        const percent = (value) => Math.max(0, Math.min(100, Number(value) || 0));
        const accuracy = percent(profile.recentAccuracy ?? (payload.totalAnswered ? (payload.totalCorrect * 100 / payload.totalAnswered) : 0));
        const trendHtml = trendItems.map((item) => {
            const value = percent(item.accuracy);
            return `
                <div class="trend-bar-item">
                    <div class="trend-bar-track"><div class="trend-bar-value">${value.toFixed(0)}%</div><div class="trend-bar-fill" style="height:${value}%"></div></div>
                    <div class="trend-bar-label">${this.escapeHtml(item.statDate || '')}</div>
                </div>
            `;
        }).join('');

        const rankHtml = (list) => list.map((item, index) => `
            <div class="dashboard-row">
                <span>${index + 1}. ${this.escapeHtml(item.name || '')}</span>
                <span>错 ${this.escapeHtml(String(item.wrongCount ?? 0))}</span>
            </div>
        `).join('');

        const sessionHtml = recentSessions.map((item) => `
            <div class="dashboard-session">
                <div class="dashboard-session-title">练习 #${this.escapeHtml(String(item.sessionId ?? ''))} · ${this.escapeHtml(String(item.accuracy ?? 0))}%</div>
                <div class="dashboard-session-meta">
                    ${item.sessionType === 'ai_practice' ? 'AI 同类题' : this.escapeHtml(item.sessionType || '练习')} · 正确 ${this.escapeHtml(String(item.correctCount ?? 0))}/${this.escapeHtml(String(item.totalCount ?? 0))} · 用时 ${this.formatDuration(item.durationSeconds)}
                </div>
            </div>
        `).join('');

        this.dashboardContent.innerHTML = `
            <div class="dashboard-shell">
                <div class="dashboard-summary-grid">
                    <div class="dashboard-summary-card"><div class="dashboard-summary-label">近期正确率</div><div class="dashboard-summary-value">${accuracy.toFixed(0)}%</div><div class="dashboard-summary-note">最近 5 次练习</div></div>
                    <div class="dashboard-summary-card"><div class="dashboard-summary-label">累计作答</div><div class="dashboard-summary-value">${this.escapeHtml(String(payload.totalAnswered ?? 0))}</div><div class="dashboard-summary-note">正确 ${this.escapeHtml(String(payload.totalCorrect ?? 0))} · 错误 ${this.escapeHtml(String(payload.totalWrong ?? 0))}</div></div>
                    <div class="dashboard-summary-card"><div class="dashboard-summary-label">真题练习</div><div class="dashboard-summary-value">${this.escapeHtml(String(payload.realExamAnswered ?? 0))}</div><div class="dashboard-summary-note">来自上传真题库</div></div>
                    <div class="dashboard-summary-card"><div class="dashboard-summary-label">AI 练习</div><div class="dashboard-summary-value">${this.escapeHtml(String(payload.aiGeneratedAnswered ?? 0))}</div><div class="dashboard-summary-note">同考点生成题</div></div>
                </div>
                <div class="dashboard-grid">
                    <section class="dashboard-card wide"><div class="dashboard-card-title">正确率趋势</div><div class="dashboard-card-body">${trendHtml ? `<div class="trend-bars">${trendHtml}</div>` : '<div class="dashboard-empty">完成练习后展示趋势</div>'}</div></section>
                    <section class="dashboard-card"><div class="dashboard-card-title">学习画像</div><div class="dashboard-card-body"><div class="dashboard-profile-name">${this.escapeHtml(profile.profileDescription || '完成更多练习后生成画像')}</div><div class="dashboard-profile-meta">薄弱科目：${this.escapeHtml(profile.weakSubject || '暂无')} · 薄弱题型：${this.escapeHtml(profile.weakQuestionType || '暂无')}</div></div></section>
                    <section class="dashboard-card"><div class="dashboard-card-title">AI 推荐复习方向</div><div class="dashboard-card-body">${recommendations.map((item) => `<div class="dashboard-bullet">${this.escapeHtml(item)}</div>`).join('') || '<div class="dashboard-empty">暂无推荐</div>'}</div></section>
                    <section class="dashboard-card"><div class="dashboard-card-title">错题科目排行</div><div class="dashboard-card-body">${rankHtml(subjectRank) || '<div class="dashboard-empty">暂无数据</div>'}</div></section>
                    <section class="dashboard-card"><div class="dashboard-card-title">错题题型排行</div><div class="dashboard-card-body">${rankHtml(questionTypeRank) || '<div class="dashboard-empty">暂无数据</div>'}</div></section>
                    <section class="dashboard-card wide"><div class="dashboard-card-title">最近练习记录</div><div class="dashboard-card-body">${sessionHtml || '<div class="dashboard-empty">暂无练习记录</div>'}</div></section>
                </div>
            </div>
        `;
    }

    formatDuration(seconds) {
        const total = Number(seconds) || 0;
        if (total < 60) return `${total} 秒`;
        return `${Math.floor(total / 60)} 分 ${total % 60} 秒`;
    }

    // 生成随机会话ID
    generateSessionId() {
        return 'session_' + Math.random().toString(36).substr(2, 9) + '_' + Date.now();
    }

    // 发送消息
    async sendMessage() {
        this.switchWorkspace('chat', false);
        let message = '';
        if (this.messageInput) {
            message = this.messageInput.value.trim();
        }
        
        if (!message) {
            this.showNotification('请输入题目内容', 'warning');
            return;
        }

        if (this.isStreaming) {
            this.showNotification('请等待当前对话完成', 'warning');
            return;
        }

        // 显示用户消息
        this.addMessage('user', message);
        
        // 清空输入框
        if (this.messageInput) {
            this.messageInput.value = '';
            this.resizeComposer();
        }

        // 设置发送状态
        this.isStreaming = true;
        this.updateUI();

        try {
            if (this.currentMode === 'quick') {
                await this.sendQuickMessage(message);
            } else if (this.currentMode === 'stream') {
                await this.sendStreamMessage(message);
            } else if (this.currentMode === 'agent') {
                await this.sendAgentMessage(message);
            }

            if (this.currentMode !== 'agent' && this.shouldShowQuestionSimilarity(message)) {
                await this.showQuestionSimilarity(message);
            }
        } catch (error) {
            console.error('发送消息失败:', error);
            this.addMessage('assistant', '抱歉，发送消息时出现错误：' + error.message);
        } finally {
            this.isStreaming = false;
            this.updateUI();
            
            // 如果当前对话是从历史记录加载的，更新历史记录
            if (this.isCurrentChatFromHistory && this.currentChatHistory.length > 0) {
                this.updateCurrentChatHistory();
                this.renderChatHistory(); // 更新历史对话列表显示
            }
        }
    }

    async sendAgentMessage(message) {
        const loadingMessage = this.addLoadingMessage('正在规划并调用学习工具...');
        try {
            const history = this.currentChatHistory.slice(0, -1).map(item => ({
                role: item.type === 'assistant' ? 'assistant' : 'user',
                content: item.content || ''
            })).filter(item => item.content);
            const response = await fetch(`${this.apiBaseUrl}/agent/chat`, {
                method: 'POST',
                headers: {'Content-Type': 'application/json'},
                body: JSON.stringify({
                    question: message,
                    userId: this.currentUserId,
                    history
                })
            });
            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }
            const data = await response.json();
            if (!data || !data.answer) {
                throw new Error('Agent 返回了空内容');
            }
            this.addMessage('assistant', data.answer);
            console.log('[Agent] 工具调用次数:', data.toolCallCount, '耗时:', data.elapsedMs);
        } finally {
            if (loadingMessage && loadingMessage.parentNode) {
                loadingMessage.parentNode.removeChild(loadingMessage);
            }
        }
    }

    // 发送即时消息（普通对话）
    async sendQuickMessage(message) {
        // 添加等待提示消息
        const loadingMessage = this.addLoadingMessage('正在思考...');
        
        try {
            const response = await fetch(`${this.apiBaseUrl}/chat`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                },
                body: JSON.stringify({
                    Id: this.sessionId,
                    Question: message,
                    UserId: this.currentUserId,
                    Mode: this.currentQueryMode
                })
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            console.log('[sendQuickMessage] 响应数据:', JSON.stringify(data));
            
            // 移除等待提示消息
            if (loadingMessage && loadingMessage.parentNode) {
                loadingMessage.parentNode.removeChild(loadingMessage);
            }
            
            // 统一响应格式：检查 data.code 或 data.message 判断请求是否成功
            if (data.code === 200 || data.message === 'success') {
                // data.data 是 ChatResponse 对象
                const chatResponse = data.data;
                
                if (chatResponse && chatResponse.success) {
                    // 成功：添加实际响应消息（即使 answer 为空也显示）
                    const answer = chatResponse.answer || '（无回复内容）';
                    this.addMessage('assistant', answer);
                } else if (chatResponse && chatResponse.errorMessage) {
                    // 业务错误
                    throw new Error(chatResponse.errorMessage);
                } else {
                    // 兜底：尝试显示任何可用内容
                    const fallbackAnswer = chatResponse?.answer || chatResponse?.errorMessage || '服务返回了空内容';
                    this.addMessage('assistant', fallbackAnswer);
                }
            } else {
                // HTTP 成功但业务失败
                throw new Error(data.message || '请求失败');
            }
        } catch (error) {
            // 出错时也要移除等待提示消息
            if (loadingMessage && loadingMessage.parentNode) {
                loadingMessage.parentNode.removeChild(loadingMessage);
            }
            throw error;
        }
    }

    // 发送流式消息
    async sendStreamMessage(message) {
        try {
            const response = await fetch(`${this.apiBaseUrl}/chat_stream`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                },
                body: JSON.stringify({
                    Id: this.sessionId,
                    Question: message,
                    UserId: this.currentUserId,
                    Mode: this.currentQueryMode
                })
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }
            
            // 创建助手消息元素
            const assistantMessageElement = this.addMessage('assistant', '', true);
            let fullResponse = '';

            // 处理流式响应
            const reader = response.body.getReader();
            const decoder = new TextDecoder();
            let buffer = '';
            let currentEvent = '';

            try {
                while (true) {
                    const { done, value } = await reader.read();
                    
                    if (done) {
                        // 流结束，使用统一的处理方法
                        this.handleStreamComplete(assistantMessageElement, fullResponse);
                        break;
                    }

                    // 解码数据并添加到缓冲区
                    buffer += decoder.decode(value, { stream: true });
                    
                    // 按行分割处理
                    const lines = buffer.split('\n');
                    // 保留最后一行（可能不完整）
                    buffer = lines.pop() || '';
                    
                    for (const line of lines) {
                        if (line.trim() === '') continue;
                        
                        console.log('[SSE调试] 收到行:', line);
                        
                        // 解析SSE格式
                        if (line.startsWith('id:')) {
                            console.log('[SSE调试] 解析到ID');
                            continue;
                        } else if (line.startsWith('event:')) {
                            // 兼容 "event:message" 和 "event: message" 两种格式
                            currentEvent = line.substring(6).trim();
                            console.log('[SSE调试] 解析到事件类型:', currentEvent);
                            // 注意：后端统一使用 "message" 事件名，真正的类型在 data 的 JSON 中
                            continue;
                        } else if (line.startsWith('data:')) {
                            // 兼容 "data:xxx" 和 "data: xxx" 两种格式
                            const rawData = line.substring(5).trim();
                            console.log('[SSE调试] 解析到数据, currentEvent:', currentEvent, ', rawData:', rawData);
                            
                            // 兼容旧格式 [DONE] 标记
                            if (rawData === '[DONE]') {
                                // 流结束标记，将内容转换为Markdown渲染
                                this.handleStreamComplete(assistantMessageElement, fullResponse);
                                return;
                            }
                            
                            // 处理 SSE 数据
                            try {
                                // 尝试解析为 SseMessage 格式的 JSON
                                const sseMessage = JSON.parse(rawData);
                                console.log('[SSE调试] 解析JSON成功:', sseMessage);
                                
                                if (sseMessage && typeof sseMessage.type === 'string') {
                                    if (sseMessage.type === 'content') {
                                        const content = sseMessage.data || '';
                                        fullResponse += content;
                                        console.log('[SSE调试] 添加内容:', content);
                                        
                                        // 实时渲染 Markdown
                                        if (assistantMessageElement) {
                                            const messageContent = assistantMessageElement.querySelector('.message-content');
                                            messageContent.innerHTML = this.renderMarkdown(fullResponse);
                                            // 高亮代码块
                                            this.highlightCodeBlocks(messageContent);
                                            this.scrollToBottom();
                                        }
                                    } else if (sseMessage.type === 'done') {
                                        console.log('[SSE调试] 收到done标记，流结束');
                                        this.handleStreamComplete(assistantMessageElement, fullResponse);
                                        return;
                                    } else if (sseMessage.type === 'error') {
                                        console.error('[SSE调试] 收到错误:', sseMessage.data);
                                        if (assistantMessageElement) {
                                            const messageContent = assistantMessageElement.querySelector('.message-content');
                                            messageContent.innerHTML = this.renderMarkdown('错误: ' + (sseMessage.data || '未知错误'));
                                        }
                                        return;
                                    }
                                } else {
                                    // 不是标准 SseMessage 格式，尝试兼容处理
                                    console.log('[SSE调试] 非标准格式，尝试兼容处理');
                                    fullResponse += rawData;
                                    if (assistantMessageElement) {
                                        const messageContent = assistantMessageElement.querySelector('.message-content');
                                        messageContent.innerHTML = this.renderMarkdown(fullResponse);
                                        this.highlightCodeBlocks(messageContent);
                                        this.scrollToBottom();
                                    }
                                }
                            } catch (e) {
                                // JSON 解析失败，尝试兼容旧格式
                                console.log('[SSE调试] JSON解析失败，使用兼容模式:', e.message);
                                if (rawData === '') {
                                    fullResponse += '\n';
                                } else {
                                    fullResponse += rawData;
                                }
                                
                                if (assistantMessageElement) {
                                    const messageContent = assistantMessageElement.querySelector('.message-content');
                                    messageContent.innerHTML = this.renderMarkdown(fullResponse);
                                    this.highlightCodeBlocks(messageContent);
                                    this.scrollToBottom();
                                }
                            }
                        }
                    }
                }
            } finally {
                reader.releaseLock();
            }
        } catch (error) {
            throw error;
        }
    }

    // 添加消息到聊天界面
    addMessage(type, content, isStreaming = false, saveToHistory = true) {
        // 检查是否是第一条消息，如果是则移除居中样式
        const isFirstMessage = this.chatMessages && this.chatMessages.querySelectorAll('.message').length === 0;
        
        // 保存消息到当前对话历史（如果不是流式消息且需要保存）
        if (!isStreaming && saveToHistory && content) {
            this.currentChatHistory.push({
                type: type,
                content: content,
                timestamp: new Date().toISOString()
            });
        }
        
        const messageDiv = document.createElement('div');
        messageDiv.className = `message ${type}${isStreaming ? ' streaming' : ''}`;

        // 如果是assistant消息，添加头像图标
        if (type === 'assistant') {
            const messageAvatar = document.createElement('div');
            messageAvatar.className = 'message-avatar';
            messageAvatar.innerHTML = `
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                    <path d="M12 2L15.09 8.26L22 9.27L17 14.14L18.18 21.02L12 17.77L5.82 21.02L7 14.14L2 9.27L8.91 8.26L12 2Z" fill="white"/>
                </svg>
            `;
            messageDiv.appendChild(messageAvatar);
        }

        // 创建消息内容包装器
        const messageContentWrapper = document.createElement('div');
        messageContentWrapper.className = 'message-content-wrapper';

        const messageContent = document.createElement('div');
        messageContent.className = 'message-content';
        
        // 如果是assistant消息且不是流式消息，使用Markdown渲染
        if (type === 'assistant' && !isStreaming) {
            messageContent.innerHTML = this.renderMarkdown(content);
            // 高亮代码块
            this.highlightCodeBlocks(messageContent);
        } else {
            // 用户消息或流式消息使用纯文本
            messageContent.textContent = content;
        }

        messageContentWrapper.appendChild(messageContent);
        messageDiv.appendChild(messageContentWrapper);

        if (this.chatMessages) {
            this.chatMessages.appendChild(messageDiv);
            
            // 如果是第一条消息，移除居中样式并添加动画
            if (isFirstMessage && this.chatContainer) {
                this.chatContainer.classList.remove('centered');
                // 添加动画类
                this.chatContainer.style.transition = 'all 0.5s ease';
            }
            
            this.scrollToBottom();
        }

        return messageDiv;
    }

    // 添加带加载动画的消息
    addLoadingMessage(content) {
        const messageDiv = document.createElement('div');
        messageDiv.className = 'message assistant';

        // 添加头像图标
        const messageAvatar = document.createElement('div');
        messageAvatar.className = 'message-avatar';
        messageAvatar.innerHTML = `
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                <path d="M12 2L15.09 8.26L22 9.27L17 14.14L18.18 21.02L12 17.77L5.82 21.02L7 14.14L2 9.27L8.91 8.26L12 2Z" fill="white"/>
            </svg>
        `;
        messageDiv.appendChild(messageAvatar);

        // 创建消息内容包装器
        const messageContentWrapper = document.createElement('div');
        messageContentWrapper.className = 'message-content-wrapper';

        const messageContent = document.createElement('div');
        messageContent.className = 'message-content loading-message-content';
        
        // 创建文本和动画容器
        const textSpan = document.createElement('span');
        textSpan.textContent = content;
        
        // 创建旋转动画图标
        const loadingIcon = document.createElement('span');
        loadingIcon.className = 'loading-spinner-icon';
        loadingIcon.innerHTML = `
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8z" fill="currentColor" opacity="0.2"/>
                <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10c1.54 0 3-.36 4.28-1l-1.5-2.6C13.64 19.62 12.84 20 12 20c-4.41 0-8-3.59-8-8s3.59-8 8-8c.84 0 1.64.38 2.18 1l1.5-2.6C13 2.36 12.54 2 12 2z" fill="currentColor"/>
            </svg>
        `;
        
        messageContent.appendChild(textSpan);
        messageContent.appendChild(loadingIcon);
        messageContentWrapper.appendChild(messageContent);
        messageDiv.appendChild(messageContentWrapper);

        if (this.chatMessages) {
            this.chatMessages.appendChild(messageDiv);
            
            // 如果是第一条消息，移除居中样式
            const isFirstMessage = this.chatMessages.querySelectorAll('.message').length === 1;
            if (isFirstMessage && this.chatContainer) {
                this.chatContainer.classList.remove('centered');
                this.chatContainer.style.transition = 'all 0.5s ease';
            }
            
            this.scrollToBottom();
        }

        return messageDiv;
    }
    
    // 检查并设置居中样式
    checkAndSetCentered() {
        if (this.chatMessages && this.chatContainer) {
            const hasMessages = this.chatMessages.querySelectorAll('.message').length > 0;
            if (!hasMessages) {
                this.chatContainer.classList.add('centered');
            } else {
                this.chatContainer.classList.remove('centered');
            }
        }
    }

    // 滚动到底部
    scrollToBottom() {
        if (this.chatScrollRegion) {
            this.chatScrollRegion.scrollTop = this.chatScrollRegion.scrollHeight;
        }
    }

    // 处理流式传输完成
    handleStreamComplete(assistantMessageElement, fullResponse) {
        if (assistantMessageElement) {
            assistantMessageElement.classList.remove('streaming');
            const messageContent = assistantMessageElement.querySelector('.message-content');
            if (messageContent) {
                messageContent.innerHTML = this.renderMarkdown(fullResponse);
                // 高亮代码块
                this.highlightCodeBlocks(messageContent);
            }
        }
        // 保存流式消息到历史记录
        if (fullResponse) {
            this.currentChatHistory.push({
                type: 'assistant',
                content: fullResponse,
                timestamp: new Date().toISOString()
            });
            // 如果当前对话是从历史记录加载的，更新历史记录
            if (this.isCurrentChatFromHistory) {
                this.updateCurrentChatHistory();
                this.renderChatHistory();
            }
        }
    }

    shouldShowQuestionSimilarity(message) {
        if (this.currentQueryMode !== 'question') {
            return false;
        }
        return Boolean(message && message.trim());
    }

    async showQuestionSimilarity(question) {
        const loadingMessage = this.addLoadingMessage('正在检索相似真题...');
        try {
            const response = await fetch(`${this.apiBaseUrl}/questions/similar`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({
                    question: question,
                    topK: this.questionSimilarityTopK
                })
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            if (!(data.code === 200 || data.message === 'success')) {
                throw new Error(data.message || '相似题检索失败');
            }

            const responseData = data.data || {};
            const items = Array.isArray(responseData.items) ? responseData.items : [];
            this.renderQuestionResults(items, {
                title: items.length > 0 ? '命中真题' : '未命中相似真题',
                subtitle: items.length > this.questionSimilarityDisplayLimit
                    ? `已按相关度展示前 ${this.questionSimilarityDisplayLimit} 条，可展开至 ${this.questionSimilarityExpandLimit} 条`
                    : (items.length > 0 ? '已按相关度展示相似真题' : '当前题目未检索到足够相似的真题'),
                badgeText: items.length > 0 ? `${Math.min(items.length, this.questionSimilarityDisplayLimit)} 道` : '0 道',
                items: items
            });
        } catch (error) {
            console.error('检索相似真题失败:', error);
            this.showNotification('相似真题检索失败: ' + error.message, 'error');
        } finally {
            if (loadingMessage && loadingMessage.parentNode) {
                loadingMessage.parentNode.removeChild(loadingMessage);
            }
        }
    }

    renderQuestionResults(items, options = {}) {
        const list = Array.isArray(options.items) ? options.items : (Array.isArray(items) ? items : []);
        const renderItems = list.slice(0, this.questionSimilarityExpandLimit);
        const collapsedLimit = Math.min(this.questionSimilarityDisplayLimit, renderItems.length);
        const expandedCount = renderItems.length;
        const hasExpandable = expandedCount > collapsedLimit;
        const messageElement = this.addMessage('assistant', '', false, false);
        if (!messageElement) {
            return;
        }
        messageElement.classList.add('question-results-message');

        const messageContent = messageElement.querySelector('.message-content');
        if (!messageContent) {
            return;
        }

        const title = options.title || '题目结果';
        const subtitle = options.subtitle || '';
        const badgeText = options.badgeText || `${Math.min(collapsedLimit, renderItems.length)} 道`;
        const cards = renderItems.map((item, index) => this.buildQuestionResultCard(item, index, true, index >= collapsedLimit)).join('');

        messageContent.innerHTML = `
            <div class="question-results-shell">
                <div class="question-results-header">
                    <div>
                        <div class="question-results-title">${this.escapeHtml(title)}</div>
                        <div class="question-results-subtitle">${this.escapeHtml(subtitle)}</div>
                    </div>
                    <div class="question-results-badge" data-question-results-badge="1">${this.escapeHtml(badgeText)}</div>
                </div>
                <div class="question-results-list">
                    ${cards || '<div class="question-result-card">没有找到匹配题目</div>'}
                </div>
                ${hasExpandable ? `
                    <div class="question-results-actions">
                        <button type="button"
                                class="question-results-expand-btn"
                                data-question-results-expand="1"
                                data-collapsed-count="${this.escapeHtml(String(collapsedLimit))}"
                                data-expanded-count="${this.escapeHtml(String(expandedCount))}"
                                data-collapsed-text="展开更多"
                                data-expanded-text="收起">
                            展开更多
                        </button>
                    </div>
                ` : ''}
            </div>
        `;
        this.bindQuestionExplainActions(messageContent);
        this.scrollToBottom();
    }

    buildQuestionResultCard(item, index, includeExplainButton = true, isCollapsed = false) {
        const metaParts = [];
        if (item.year) metaParts.push(String(item.year));
        if (item.subject) metaParts.push(item.subject);
        if (item.questionType) metaParts.push(item.questionType);

        const options = Array.isArray(item.options) ? item.options : [];
        const optionHtml = options.map((option) => {
            const correctClass = option.correct ? ' is-correct' : '';
            const suffix = option.correct ? '（答案）' : '';
            return `<div class="question-result-option${correctClass}">${this.escapeHtml(option.optionKey || '')}：${this.escapeHtml(option.optionText || '')}${suffix}</div>`;
        }).join('');

        const footerParts = [];
        if (item.answer) footerParts.push(`答案：${item.answer}`);
        if (item.analysis) footerParts.push(`解析：${item.analysis}`);

        const stem = item.stem || '（无题干）';
        return `
            <article class="question-result-card${isCollapsed ? ' is-collapsed' : ''}"${isCollapsed ? ' data-question-result-extra="1"' : ''}>
                <div class="question-result-meta">
                    <span class="question-result-pill">真题 ${index + 1}</span>
                    ${metaParts.map(part => `<span class="question-result-pill">${this.escapeHtml(part)}</span>`).join('')}
                </div>
                <div class="question-result-stem">${this.escapeHtml(stem)}</div>
                ${options.length > 0 ? `<div class="question-result-options">${optionHtml}</div>` : ''}
                <div class="question-result-footer">
                    ${footerParts.map(part => `<div>${this.escapeHtml(part)}</div>`).join('')}
                    ${includeExplainButton && item.questionId != null ? `<div><button type="button" class="question-explain-btn" data-question-explain="1" data-question-id="${this.escapeHtml(String(item.questionId))}">讲解</button></div>` : ''}
                </div>
            </article>
        `;
    }

    bindQuestionExplainActions(container) {
        if (!container || container.dataset.explainBound === '1') {
            return;
        }
        container.dataset.explainBound = '1';
        container.addEventListener('click', (e) => {
            const expandButton = e.target.closest('[data-question-results-expand="1"]');
            if (expandButton) {
                this.toggleQuestionResultsExpansion(container, expandButton);
                return;
            }
            const button = e.target.closest('[data-question-explain="1"]');
            if (!button) {
                return;
            }
            const questionId = button.getAttribute('data-question-id');
            if (questionId) {
                this.explainQuestion(questionId);
            }
        });
    }

    toggleQuestionResultsExpansion(container, button) {
        if (!container || !button) {
            return;
        }

        const isExpanded = button.dataset.expanded === '1';
        const extraCards = container.querySelectorAll('[data-question-result-extra="1"]');
        const collapsedCount = Number(button.dataset.collapsedCount || this.questionSimilarityDisplayLimit);
        const expandedCount = Number(button.dataset.expandedCount || this.questionSimilarityExpandLimit);
        const badge = container.querySelector('[data-question-results-badge="1"]');

        extraCards.forEach((card) => {
            card.classList.toggle('is-collapsed', isExpanded);
        });

        button.dataset.expanded = isExpanded ? '0' : '1';
        button.textContent = isExpanded
            ? (button.dataset.collapsedText || '展开更多')
            : (button.dataset.expandedText || '收起');

        if (badge) {
            badge.textContent = isExpanded ? `${collapsedCount} 道` : `${Math.min(expandedCount, this.questionSimilarityExpandLimit)} 道`;
        }
    }

    async explainQuestion(questionId) {
        if (!questionId) {
            return;
        }

        this.switchWorkspace('chat');
        const loadingMessage = this.addLoadingMessage('正在生成本题讲解...');

        try {
            const response = await fetch(`${this.apiBaseUrl}/questions/explain`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({
                    questionId: Number(questionId),
                    topK: this.questionSimilarityTopK
                })
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            if (!(data.code === 200 || data.message === 'success')) {
                throw new Error(data.message || '讲解失败');
            }

            this.renderQuestionExplain(data.data);
        } catch (error) {
            console.error('生成讲解失败:', error);
            this.showNotification('生成讲解失败: ' + error.message, 'error');
        } finally {
            if (loadingMessage && loadingMessage.parentNode) {
                loadingMessage.parentNode.removeChild(loadingMessage);
            }
        }
    }

    renderQuestionExplain(payload) {
        const messageElement = this.addMessage('assistant', '', false, false);
        if (!messageElement) {
            return;
        }

        messageElement.classList.add('question-results-message');
        const messageContent = messageElement.querySelector('.message-content');
        if (!messageContent) {
            return;
        }

        const sourceQuestion = payload?.sourceQuestion || null;
        const similarQuestions = Array.isArray(payload?.similarQuestions) ? payload.similarQuestions.slice(0, this.questionSimilarityExpandLimit) : [];
        const explanationHtml = this.renderMarkdown(payload?.explanation || '');

        const sourceCard = sourceQuestion ? this.buildQuestionResultCard(sourceQuestion, 0, false) : '';
        const collapsedLimit = Math.min(this.questionSimilarityDisplayLimit, similarQuestions.length);
        const hasExpandable = similarQuestions.length > collapsedLimit;
        const similarCards = similarQuestions
            .map((item, index) => this.buildQuestionResultCard(item, index, false, index >= collapsedLimit))
            .join('');

        messageContent.innerHTML = `
            <div class="question-results-shell">
                <div class="question-results-header">
                    <div>
                        <div class="question-results-title">本题讲解</div>
                        <div class="question-results-subtitle">${this.escapeHtml(sourceQuestion?.stem || payload?.query || '')}</div>
                    </div>
                    <div class="question-results-badge">讲解</div>
                </div>
                ${sourceCard ? `<div class="question-results-list">${sourceCard}</div>` : ''}
                <div class="question-explain-body">
                    ${explanationHtml}
                </div>
                ${similarQuestions.length > 0 ? `
                    <div class="question-results-header">
                        <div>
                            <div class="question-results-title">相似真题列表</div>
                            <div class="question-results-subtitle">仅展示系统真实命中的题目</div>
                        </div>
                        <div class="question-results-badge" data-question-results-badge="1">${Math.min(collapsedLimit, similarQuestions.length)} 道</div>
                    </div>
                    <div class="question-results-list">
                        ${similarCards}
                    </div>
                    ${hasExpandable ? `
                        <div class="question-results-actions">
                            <button type="button"
                                    class="question-results-expand-btn"
                                    data-question-results-expand="1"
                                    data-collapsed-count="${this.escapeHtml(String(collapsedLimit))}"
                                    data-expanded-count="${this.escapeHtml(String(similarQuestions.length))}"
                                    data-collapsed-text="展开更多"
                                    data-expanded-text="收起">
                                展开更多
                            </button>
                        </div>
                    ` : ''}
                ` : ''}
            </div>
        `;
        this.bindQuestionExplainActions(messageContent);
        this.highlightCodeBlocks(messageContent);
        this.scrollToBottom();
    }

    // 显示通知
    showNotification(message, type = 'info') {
        const notification = document.createElement('div');
        notification.className = `notification ${type}`;
        notification.textContent = message;
        document.body.appendChild(notification);

        // 3秒后自动移除
        setTimeout(() => {
            notification.style.animation = 'slideOut 0.3s ease';
            setTimeout(() => {
                if (notification.parentNode) {
                    notification.parentNode.removeChild(notification);
                }
            }, 300);
        }, 3000);
    }

    // 处理文件选择
    handleFileSelect(event) {
        const file = event.target.files[0];
        if (file) {
            // 验证文件格式
            if (!this.validateFileType(file)) {
                this.showNotification('只支持上传 TXT 或 Markdown (.md) 格式的讲义或题目解析', 'error');
                this.fileInput.value = '';
                return;
            }
            if (this.pendingUploadType === 'question') {
                this.importQuestionMarkdown(file);
            } else {
                this.uploadFile(file);
            }
        }
    }

    // 验证文件类型
    validateFileType(file) {
        const fileName = file.name.toLowerCase();
        const allowedExtensions = ['.txt', '.md', '.markdown'];
        return allowedExtensions.some(ext => fileName.endsWith(ext));
    }

    // 上传讲义到资料库
    async uploadFile(file) {
        // 再次验证文件类型（双重保险）
        if (!this.validateFileType(file)) {
            this.showNotification('只支持上传 TXT 或 Markdown (.md) 格式的讲义或题目解析', 'error');
            return;
        }

        // 验证文件大小（限制为50MB）
        const maxSize = 50 * 1024 * 1024;
        if (file.size > maxSize) {
            this.showNotification('文件大小不能超过50MB', 'error');
            return;
        }

        // 锁定前端并显示上传遮罩层
        this.isStreaming = true;
        this.updateUI();
        this.showUploadOverlay(true, file.name);

        try {
            // 创建 FormData
            const formData = new FormData();
            formData.append('file', file);
            formData.append('docType', 'document');

            // 发送上传请求
            const response = await fetch(`${this.apiBaseUrl}/upload`, {
                method: 'POST',
                body: formData
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();

            if ((data.code === 200 || data.message === 'success') && data.data) {
                if (data.data.ingestJobId) {
                    await this.waitForIngestJob(data.data.ingestJobId, file.name);
                }
                const successMessage = `${file.name} 已加入公考资料库`;
                if (this.activeWorkspace === 'chat') {
                    this.addMessage('assistant', successMessage, false, true);
                }
                this.showNotification(successMessage, 'success');
                await this.refreshUploadRecords();
            } else {
                throw new Error(data.message || '上传失败');
            }
        } catch (error) {
            console.error('文件上传失败:', error);
            this.showNotification('文件上传失败: ' + error.message, 'error');
        } finally {
            // 清空文件输入
            if (this.fileInput) {
                this.fileInput.value = '';
            }
            // 解锁前端
            this.isStreaming = false;
            this.showUploadOverlay(false);
            this.updateUI();
        }
    }

    async waitForIngestJob(jobId, fileName) {
        const deadline = Date.now() + 10 * 60 * 1000;
        while (Date.now() < deadline) {
            const response = await fetch(`${this.apiBaseUrl}/upload/jobs/${jobId}`);
            if (!response.ok) {
                throw new Error(`入库任务查询失败: ${response.status}`);
            }
            const payload = await response.json();
            const job = payload.data;
            if (!job) {
                throw new Error(payload.message || '入库任务不存在');
            }

            if (this.uploadOverlayFileName) {
                this.uploadOverlayFileName.textContent = `${fileName} · 正在索引 ${job.progress || 0}%`;
            }
            if (job.status === 'SUCCESS') {
                return job;
            }
            if (job.status === 'FAILED' || job.status === 'DEAD') {
                throw new Error(job.errorMessage || '资料入库失败');
            }
            await new Promise(resolve => setTimeout(resolve, 1000));
        }
        throw new Error('资料仍在后台处理中，请稍后在上传记录中查看');
    }

    // 导入真题 Markdown 到题库
    async importQuestionMarkdown(file) {
        if (!this.validateFileType(file)) {
            this.showNotification('只支持上传 TXT 或 Markdown (.md) 格式的真题文件', 'error');
            return;
        }

        const maxSize = 50 * 1024 * 1024;
        if (file.size > maxSize) {
            this.showNotification('文件大小不能超过50MB', 'error');
            return;
        }

        this.isStreaming = true;
        this.updateUI();
        this.showUploadOverlay(true, file.name);

        try {
            const formData = new FormData();
            formData.append('file', file);
            formData.append('docType', 'question');

            const response = await fetch(`${this.apiBaseUrl}/questions/import`, {
                method: 'POST',
                body: formData
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();

            if ((data.code === 200 || data.message === 'success') && data.data) {
                const result = data.data;
                if (result.ingestJobId) {
                    await this.waitForIngestJob(result.ingestJobId, file.name);
                }
                const hasImportCounts = Number.isFinite(result.importedQuestionCount)
                    && Number.isFinite(result.parsedQuestionCount);
                const successMessage = hasImportCounts
                    ? `${file.name} 已导入题库：成功 ${result.importedQuestionCount} 道，共解析 ${result.parsedQuestionCount} 道`
                    : `${file.name} 已成功导入题库`;
                if (this.activeWorkspace === 'chat') {
                    this.addMessage('assistant', successMessage, false, true);
                }
                this.showNotification(successMessage, 'success');
                await this.refreshUploadRecords();
                if (this.activeWorkspace === 'knowledge') {
                    await this.loadQuestionBank();
                }
            } else {
                throw new Error(data.message || '导入失败');
            }
        } catch (error) {
            console.error('真题导入失败:', error);
            this.showNotification('真题导入失败: ' + error.message, 'error');
        } finally {
            if (this.fileInput) {
                this.fileInput.value = '';
            }
            this.pendingUploadType = 'document';
            this.isStreaming = false;
            this.showUploadOverlay(false);
            this.updateUI();
        }
    }

    getPracticeSourceText() {
        const practiceText = this.practiceSourceInput ? this.practiceSourceInput.value.trim() : '';
        if (practiceText) {
            return practiceText;
        }
        const inputText = this.messageInput ? this.messageInput.value.trim() : '';
        if (inputText) {
            return inputText;
        }

        return this.getLatestUserQuestion();
    }

    async startAiPractice() {
        if (this.isStreaming) {
            this.showNotification('请等待当前对话完成后再开始刷题', 'warning');
            return;
        }

        const sourceText = this.getPracticeSourceText();
        if (!sourceText) {
            this.switchWorkspace('practice', false);
            this.showNotification('请先粘贴一道题，或使用最近一道题', 'warning');
            return;
        }

        this.switchWorkspace('practice', false);
        if (this.practiceSourceInput && !this.practiceSourceInput.value.trim()) {
            this.practiceSourceInput.value = sourceText;
        }
        this.isStreaming = true;
        this.updateUI();
        if (this.practiceContent) {
            this.practiceContent.innerHTML = '<div class="empty-state compact"><div class="empty-icon"><span class="loading-spinner-icon">◌</span></div><h3>正在生成同类练习</h3><p>模型正在提取考点并编写 3 道新题</p></div>';
        }

        try {
            const response = await fetch(`${this.apiBaseUrl}/practice/generate`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({
                    questionText: sourceText,
                    count: 3
                })
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            if (!(data.code === 200 || data.message === 'success')) {
                throw new Error(data.message || 'AI 刷题失败');
            }

            this.renderPracticeQuestions(data.data);
            this.saveActivePracticeSession(data.data);
        } catch (error) {
            console.error('AI 刷题失败:', error);
            this.showNotification('AI 刷题失败: ' + error.message, 'error');
            if (this.practiceContent) {
                this.practiceContent.innerHTML = `<div class="empty-state compact"><h3>生成失败</h3><p>${this.escapeHtml(error.message)}</p></div>`;
            }
        } finally {
            this.isStreaming = false;
            this.updateUI();
        }
    }

    async restoreActivePracticeSession() {
        const sessionId = this.loadActivePracticeSessionId();
        if (!sessionId) {
            return;
        }

        try {
            const response = await fetch(`${this.apiBaseUrl}/practice/session/${encodeURIComponent(sessionId)}`, {
                method: 'GET'
            });
            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            if (!(data.code === 200 || data.message === 'success')) {
                this.clearActivePracticeSession(sessionId);
                return;
            }

            const payload = data.data || {};
            if (payload.status && payload.status !== 'ongoing') {
                this.clearActivePracticeSession(sessionId);
                this.savePracticeSessionRecord(payload, 'completed');
                return;
            }

            if (Array.isArray(payload.questions) && payload.questions.length > 0) {
                this.renderPracticeQuestions(payload, true);
                this.savePracticeSessionRecord(payload, 'ongoing');
                if (this.practiceDraftDot) this.practiceDraftDot.hidden = false;
            } else {
                this.clearActivePracticeSession(sessionId);
            }
        } catch (error) {
            console.warn('恢复练习会话失败:', error);
        }
    }

    renderPracticeQuestions(payload, restored = false) {
        if (!payload || !Array.isArray(payload.questions) || payload.questions.length === 0) {
            this.showNotification('AI 没有生成可用练习题', 'warning');
            return;
        }

        this.currentPracticeSessionId = payload.sessionId || null;
        this.currentPracticeQuestions = payload.questions;
        this.currentPracticeAnswers = this.normalizePracticeAnswerMap(payload.answers || {});

        if (!this.practiceContent) return;
        this.practiceContent.innerHTML = '';
        const messageElement = document.createElement('div');
        messageElement.className = 'practice-workspace-result';
        messageElement.innerHTML = '<div class="message-content"></div>';
        this.practiceContent.appendChild(messageElement);
        this.currentPracticeMessageElement = messageElement;

        const messageContent = messageElement.querySelector('.message-content');
        if (!messageContent) {
            return;
        }

        const cards = this.currentPracticeQuestions.map((item, index) => this.buildPracticeQuestionCard(item, index)).join('');
        const sessionTag = this.currentPracticeSessionId ? `会话 ${this.currentPracticeSessionId}` : '练习会话';
        messageContent.innerHTML = `
            <div class="practice-shell">
                <div class="question-results-header">
                    <div>
                        <div class="question-results-title">${restored ? '继续 AI 刷题' : 'AI 刷题'}</div>
                        <div class="question-results-subtitle">${this.escapeHtml(sessionTag)}${restored ? ' · 已恢复未完成练习' : ''}</div>
                    </div>
                    <div class="question-results-badge">${this.currentPracticeQuestions.length} 道</div>
                </div>
                ${restored ? '<div class="practice-restore-notice">这是上次未提交的练习，系统最多保留 7 天；超过 7 天未提交会自动重置。</div>' : ''}
                <div class="practice-list">
                    ${cards}
                </div>
                <div class="practice-actions">
                    <button type="button" class="practice-submit-btn" data-practice-submit="1">提交全部</button>
                </div>
            </div>
        `;

        messageContent.addEventListener('change', (e) => {
            const input = e.target;
            if (!input || input.tagName !== 'INPUT' || input.type !== 'radio') {
                return;
            }
            const questionId = input.getAttribute('data-question-id');
            const answer = input.getAttribute('data-answer') || '';
            if (questionId) {
                this.currentPracticeAnswers[questionId] = answer;
                this.savePracticeDraft();
            }

            const card = input.closest('.practice-question-card');
            if (card) {
                card.querySelectorAll('.practice-option').forEach((label) => {
                    label.classList.remove('is-checked');
                });
                const label = input.closest('.practice-option');
                if (label) {
                    label.classList.add('is-checked');
                }
            }
        });

        const submitBtn = messageContent.querySelector('[data-practice-submit="1"]');
        if (submitBtn) {
            submitBtn.addEventListener('click', () => this.submitPracticeAnswers());
        }

        if (this.practiceDraftDot) this.practiceDraftDot.hidden = false;
        this.refreshIcons();
        messageElement.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }

    buildPracticeQuestionCard(item, index) {
        const metaParts = [];
        metaParts.push('AI原创');
        if (item.subject) metaParts.push(item.subject);
        if (item.questionType) metaParts.push(item.questionType);

        const questionId = item.questionId || `practice_${index}`;
        const options = Array.isArray(item.options) ? item.options : [];
        const optionHtml = options.map((option) => {
            const optionKey = option.optionKey || '';
            const optionText = option.optionText || '';
            const radioName = `practice-${this.currentPracticeSessionId || 'session'}-${questionId}`;
            const checked = this.normalizePracticeAnswer(this.currentPracticeAnswers[String(questionId)]) === this.normalizePracticeAnswer(optionKey);
            return `
                <label class="practice-option${checked ? ' is-checked' : ''}">
                    <input type="radio" name="${this.escapeHtml(radioName)}" data-question-id="${this.escapeHtml(String(questionId))}" data-answer="${this.escapeHtml(optionKey)}" value="${this.escapeHtml(optionKey)}"${checked ? ' checked' : ''}>
                    <span><strong>${this.escapeHtml(optionKey)}</strong>${this.escapeHtml(optionText)}</span>
                </label>
            `;
        }).join('');

        return `
            <article class="practice-question-card" data-question-id="${this.escapeHtml(String(questionId))}">
                <div class="question-result-meta">
                    <span class="question-result-pill">练习 ${index + 1}</span>
                    ${metaParts.map(part => `<span class="question-result-pill">${this.escapeHtml(part)}</span>`).join('')}
                </div>
                <div class="question-result-stem">${this.escapeHtml(item.stem || '（无题干）')}</div>
                <div class="practice-option-list">
                    ${optionHtml}
                </div>
            </article>
        `;
    }

    async submitPracticeAnswers() {
        if (!this.currentPracticeSessionId) {
            this.showNotification('当前没有可提交的练习会话', 'warning');
            return;
        }

        const answers = this.currentPracticeQuestions.map((item) => {
            const questionId = String(item.questionId);
            return {
                questionId: item.questionId,
                userAnswer: this.currentPracticeAnswers[questionId] || '',
                answerSeconds: null
            };
        });

        const hasBlankAnswer = answers.some((item) => !item.userAnswer);
        if (hasBlankAnswer) {
            this.showNotification('先把每道题都选完再提交', 'warning');
            return;
        }

        this.isStreaming = true;
        this.updateUI();
        const submitButton = this.currentPracticeMessageElement?.querySelector('[data-practice-submit="1"]');
        if (submitButton) {
            submitButton.disabled = true;
            submitButton.textContent = '正在批改...';
        }

        try {
            const response = await fetch(`${this.apiBaseUrl}/practice/submit`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({
                    sessionId: this.currentPracticeSessionId,
                    answers: answers
                })
            });

            if (!response.ok) {
                throw new Error(`HTTP错误: ${response.status}`);
            }

            const data = await response.json();
            if (!(data.code === 200 || data.message === 'success')) {
                throw new Error(data.message || '提交失败');
            }

            this.renderPracticeResults(data.data);
            this.clearActivePracticeSession(this.currentPracticeSessionId);
            this.savePracticeSessionRecord(data.data, 'completed');
            if (this.practiceDraftDot) this.practiceDraftDot.hidden = true;
        } catch (error) {
            console.error('提交练习答案失败:', error);
            this.showNotification('提交练习答案失败: ' + error.message, 'error');
        } finally {
            this.isStreaming = false;
            this.updateUI();
            if (submitButton && submitButton.isConnected) {
                submitButton.disabled = false;
                submitButton.textContent = '提交全部';
            }
        }
    }

    renderPracticeResults(payload) {
        if (!this.currentPracticeMessageElement) {
            return;
        }

        const messageContent = this.currentPracticeMessageElement.querySelector('.message-content');
        if (!messageContent) {
            return;
        }

        const resultMap = new Map();
        if (payload && Array.isArray(payload.results)) {
            payload.results.forEach((item) => {
                if (item && item.questionId != null) {
                    resultMap.set(String(item.questionId), item);
                }
            });
        }

        const cards = this.currentPracticeQuestions.map((question, index) => {
            const result = resultMap.get(String(question.questionId)) || {};
            return this.buildPracticeResultCard(question, result, index);
        }).join('');

        const correctCount = payload?.correctCount || 0;
        const wrongCount = payload?.wrongCount || 0;
        const totalCount = payload?.totalCount || this.currentPracticeQuestions.length;
        const finishedAt = payload?.finishedAt ? new Date(payload.finishedAt).toLocaleString() : '';

        messageContent.innerHTML = `
            <div class="practice-shell">
                <div class="question-results-header">
                    <div>
                        <div class="question-results-title">AI 刷题结果</div>
                        <div class="question-results-subtitle">正确 ${correctCount} / ${totalCount}，错误 ${wrongCount}${finishedAt ? ` · ${this.escapeHtml(finishedAt)}` : ''}</div>
                    </div>
                    <div class="question-results-badge">已批改</div>
                </div>
                <div class="practice-list">
                    ${cards}
                </div>
            </div>
        `;
        this.bindQuestionExplainActions(messageContent);
        this.currentPracticeMessageElement.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }

    buildPracticeResultCard(question, result, index) {
        const metaParts = [];
        metaParts.push('AI原创');
        if (question.subject) metaParts.push(question.subject);
        if (question.questionType) metaParts.push(question.questionType);

        const userAnswer = this.normalizePracticeAnswer(result.userAnswer);
        const correctAnswer = this.normalizePracticeAnswer(result.correctAnswer);
        const options = Array.isArray(question.options) ? question.options : [];
        const optionHtml = options.map((option) => {
            const key = this.normalizePracticeAnswer(option.optionKey);
            const classes = ['question-result-option'];
            if (key && correctAnswer.includes(key)) {
                classes.push('is-correct');
            }
            if (key && userAnswer.includes(key)) {
                classes.push('is-selected');
                if (!correctAnswer.includes(key)) {
                    classes.push('is-wrong');
                }
            }
            return `<div class="${classes.join(' ')}"><strong>${this.escapeHtml(option.optionKey || '')}</strong>${this.escapeHtml(option.optionText || '')}</div>`;
        }).join('');

        const footerParts = [];
        footerParts.push(`你的答案：${userAnswer || '未作答'}`);
        const feedbackLines = this.sanitizePracticeFeedback(result.aiFeedback);
        if (feedbackLines.length > 0) {
            footerParts.push(...feedbackLines);
        } else {
            footerParts.push(`正确答案：${correctAnswer || '未知'}`);
        }

        const statusText = this.normalizePracticeAnswer(userAnswer) === this.normalizePracticeAnswer(correctAnswer) ? '正确' : '错误';
        return `
            <article class="question-result-card">
                <div class="question-result-meta">
                    <span class="question-result-pill">题目 ${index + 1}</span>
                    <span class="question-result-pill">${statusText}</span>
                    ${metaParts.map(part => `<span class="question-result-pill">${this.escapeHtml(part)}</span>`).join('')}
                </div>
                <div class="question-result-stem">${this.escapeHtml(question.stem || '（无题干）')}</div>
                <div class="question-result-options">
                    ${optionHtml}
                </div>
                <div class="question-result-footer">
                    ${footerParts.map(part => `<div>${this.escapeHtml(part)}</div>`).join('')}
                    ${question.questionId != null ? `<div><button type="button" class="question-explain-btn" data-question-explain="1" data-question-id="${this.escapeHtml(String(question.questionId))}">讲解</button></div>` : ''}
                </div>
            </article>
        `;
    }

    sanitizePracticeFeedback(feedback) {
        if (!feedback) return [];

        const hiddenFieldPattern = /^(sourceType|subject|questionType|questionTag|difficulty)\s*:/i;
        const sanitized = String(feedback)
            .replace(/---\s*sourceType\s*:[\s\S]*?---/gi, '')
            .replace(/建议复习点：[^\r\n]*/g, '');
        return sanitized
            .split(/\r?\n/)
            .map((line) => line.trim())
            .filter((line) => line && line !== '---')
            .filter((line) => !hiddenFieldPattern.test(line))
            .filter((line) => !line.startsWith('建议复习点：'));
    }

    normalizePracticeAnswer(answer) {
        if (!answer) {
            return '';
        }
        return String(answer).replace(/[^A-Za-z]/g, '').toUpperCase();
    }

    normalizePracticeAnswerMap(answers) {
        const normalized = {};
        if (!answers || typeof answers !== 'object') {
            return normalized;
        }
        Object.keys(answers).forEach((questionId) => {
            const answer = this.normalizePracticeAnswer(answers[questionId]);
            if (questionId && answer) {
                normalized[String(questionId)] = answer;
            }
        });
        return normalized;
    }

    buildPracticeAnswerItems(includeBlank) {
        return this.currentPracticeQuestions.map((item) => {
            const questionId = String(item.questionId);
            const userAnswer = this.currentPracticeAnswers[questionId] || '';
            if (!includeBlank && !userAnswer) {
                return null;
            }
            return {
                questionId: item.questionId,
                userAnswer: userAnswer,
                answerSeconds: null
            };
        }).filter(Boolean);
    }

    savePracticeDraft() {
        if (!this.currentPracticeSessionId) {
            return;
        }

        this.savePracticeSessionRecord({
            sessionId: this.currentPracticeSessionId,
            sessionType: 'ai_practice',
            questions: this.currentPracticeQuestions,
            answers: this.currentPracticeAnswers
        }, 'ongoing');

        fetch(`${this.apiBaseUrl}/practice/session/${encodeURIComponent(this.currentPracticeSessionId)}/draft`, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({
                sessionId: this.currentPracticeSessionId,
                answers: this.buildPracticeAnswerItems(false)
            })
        }).catch((error) => {
            console.warn('保存练习草稿失败:', error);
        });
    }

    saveActivePracticeSession(payload) {
        if (!payload || !payload.sessionId) {
            return;
        }
        try {
            localStorage.setItem(this.activePracticeStorageKey, String(payload.sessionId));
        } catch (error) {
            console.warn('保存当前练习会话失败:', error);
        }
        this.savePracticeSessionRecord(payload, payload.status || 'ongoing');
    }

    loadActivePracticeSessionId() {
        try {
            return localStorage.getItem(this.activePracticeStorageKey);
        } catch (error) {
            return null;
        }
    }

    clearActivePracticeSession(sessionId) {
        try {
            const activeId = localStorage.getItem(this.activePracticeStorageKey);
            if (!sessionId || String(activeId) === String(sessionId)) {
                localStorage.removeItem(this.activePracticeStorageKey);
            }
        } catch (error) {
            console.warn('清理当前练习会话失败:', error);
        }
    }

    savePracticeSessionRecord(payload, status) {
        if (!payload || !payload.sessionId) {
            return;
        }
        try {
            const stored = localStorage.getItem(this.practiceSessionRecordsKey);
            const records = stored ? JSON.parse(stored) : [];
            const safeRecords = Array.isArray(records) ? records : [];
            const questions = Array.isArray(payload.questions) ? payload.questions : this.currentPracticeQuestions;
            const existingIndex = safeRecords.findIndex((item) => String(item.sessionId) === String(payload.sessionId));
            const record = {
                sessionId: payload.sessionId,
                sessionType: payload.sessionType || 'ai_practice',
                status: status || payload.status || 'ongoing',
                questionCount: questions.length || 0,
                updatedAt: Date.now()
            };
            if (existingIndex >= 0) {
                safeRecords[existingIndex] = Object.assign({}, safeRecords[existingIndex], record);
            } else {
                safeRecords.unshift(record);
            }
            localStorage.setItem(this.practiceSessionRecordsKey, JSON.stringify(safeRecords.slice(0, 10)));
        } catch (error) {
            console.warn('保存练习会话记录失败:', error);
        }
    }

    // 格式化文件大小
    formatFileSize(bytes) {
        if (bytes === 0) return '0 Bytes';
        const k = 1024;
        const sizes = ['Bytes', 'KB', 'MB', 'GB'];
        const i = Math.floor(Math.log(bytes) / Math.log(k));
        return Math.round(bytes / Math.pow(k, i) * 100) / 100 + ' ' + sizes[i];
    }

    // HTML转义
    escapeHtml(text) {
        const div = document.createElement('div');
        div.textContent = text;
        return div.innerHTML;
    }

    // 显示/隐藏上传状态
    showUploadOverlay(show, fileName = '') {
        if (!this.uploadOverlay) return;
        this.uploadOverlay.hidden = !show;
        if (this.uploadOverlayFileName) {
            this.uploadOverlayFileName.textContent = show && fileName
                ? `正在处理 ${fileName}，请稍候`
                : '分片、向量化与写入需要一点时间';
        }
        this.refreshIcons();
    }
}

// 初始化应用
document.addEventListener('DOMContentLoaded', () => {
    new SuperBizAgentApp();
});
