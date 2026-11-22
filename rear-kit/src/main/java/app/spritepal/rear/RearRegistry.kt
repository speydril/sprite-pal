package app.spritepal.rear

/**
 * The pages, sheets and actions this app offers on the rear display. Filled from `Application.onCreate`,
 * which runs in every process of the app (main and `:rear`), so both sides see the same set. No
 * reflection or service loading: what is registered there is all there is.
 *
 * The app uses the one instance in [RearKit.registry]; this class is separate so it can be
 * tested on its own.
 */
class RearRegistry {
    private val pageMap = LinkedHashMap<String, RearPage>()
    private val actionMap = LinkedHashMap<String, RearAction>()
    private val sheetMap = LinkedHashMap<String, RearSheet>()

    /** In registration order. */
    val pages: List<RearPage> get() = synchronized(this) { pageMap.values.toList() }

    /** In registration order (built-in actions first). */
    val actions: List<RearAction> get() = synchronized(this) { actionMap.values.toList() }

    /** In registration order; at most one per [SheetEdge]. */
    val sheets: List<RearSheet> get() = synchronized(this) { sheetMap.values.toList() }

    /** The page shown when nothing else is chosen: the first one registered; "" when none is. */
    val defaultPageId: String get() = synchronized(this) { pageMap.keys.firstOrNull() ?: "" }

    /** Adds [page]. Throws on a malformed id or one that is already taken. */
    fun register(page: RearPage): RearRegistry = synchronized(this) {
        requireValidId(page.id)
        require(page.id !in pageMap) { "a page with id '${page.id}' is already registered" }
        pageMap[page.id] = page
        this
    }

    /** Adds [action]. Throws on a malformed id or one that is already taken. */
    fun register(action: RearAction): RearRegistry = synchronized(this) {
        requireValidId(action.id)
        require(action.id !in actionMap) { "an action with id '${action.id}' is already registered" }
        actionMap[action.id] = action
        this
    }

    /**
     * Adds [sheet]. Throws on a malformed id, one that is already taken, or an edge another sheet
     * already slides in from (one gesture cannot open two things).
     */
    fun register(sheet: RearSheet): RearRegistry = synchronized(this) {
        requireValidId(sheet.id)
        require(sheet.id !in sheetMap) { "a sheet with id '${sheet.id}' is already registered" }
        val rival = sheetMap.values.firstOrNull { it.edge == sheet.edge }
        require(rival == null) { "sheet '${sheet.id}': the ${sheet.edge} edge is already '${rival?.id}'s" }
        sheetMap[sheet.id] = sheet
        this
    }

    /** The page to show for [id]: that page, or the default one when [id] is blank or unknown. */
    fun pageFor(id: String): RearPage? = synchronized(this) { pageMap[id] ?: pageMap.values.firstOrNull() }

    fun action(id: String): RearAction? = synchronized(this) { actionMap[id] }

    fun sheet(id: String): RearSheet? = synchronized(this) { sheetMap[id] }

    private fun requireValidId(id: String) {
        require(ID.matches(id)) { "ids are lower-case letters, digits, '.', '_' or '-': '$id'" }
    }

    private companion object {
        val ID = Regex("""[a-z0-9][a-z0-9._-]*""")
    }
}
