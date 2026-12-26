package portalmaranata.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import portalmaranata.dados.*

@Composable
fun TelaNivel(vm: PortalViewModel, acoes: Acoes, a: Acesso) {
    val abas = when (a.nivel) {
        NivelIgreja.IGREJA -> listOf("Resumo", "Grupos", "Liderança")
        NivelIgreja.GRUPO -> listOf("Membros", "Resumo")
        else -> listOf("Resumo", "Buscar membro", "Liderança")
    }
    var aba by remember(a) { mutableIntStateOf(0) }
    Pagina(a.nome.ifEmpty { a.nivel.rotulo }, vm::voltar) { espaco ->
        Column(Modifier.padding(espaco)) {
            PrimaryTabRow(aba) { abas.forEachIndexed { i, t -> Tab(aba == i, { aba = i }, text = { Text(t) }) } }
            when (abas[aba]) {
                "Resumo" -> Resumo(vm, a)
                "Grupos" -> Grupos(vm, acoes, a)
                "Membros" -> Membros(vm, a)
                "Buscar membro" -> Buscar(vm, a)
                else -> Lideranca(vm, a)
            }
        }
    }
}

@Composable
private fun Rolagem(conteudo: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp), content = conteudo)

@Composable
private fun Resumo(vm: PortalViewModel, a: Acesso) = Rolagem {
    Secao("Informações")
    Mostrar(carregar(vm, a) { vm.repo.info(a) }) { o -> Cartao { Informacoes(o) } }
    Secao("Censo por categoria")
    Mostrar(carregar(vm, a) { vm.repo.censo(a) }) { linhas ->
        if (linhas.isEmpty()) Aviso("Sem dados de censo.") else Cartao {
            LinhaTabela(listOf("Categoria", "Membros", "Visit.", "Total"), cabecalho = true)
            linhas.forEach { LinhaTabela(listOf(it.categoria, it.membros, it.visitantes, it.total)) }
        }
    }
    Secao("Obreiros")
    Mostrar(carregar(vm, a) { vm.repo.obreiros(a) }) { linhas ->
        if (linhas.isEmpty()) Aviso("Sem dados de obreiros.") else Cartao { linhas.forEach { LinhaTabela(listOf(it.nome, it.total)) } }
    }
}

@Composable
private fun Informacoes(o: JSONObject) {
    val resp = o.optJSONObject("responsavel")
    Campo("Nome", o.texto("nome"))
    Campo("Endereço", listOf(o.texto("endereco"), o.texto("bairro"), o.texto("cidade"), o.texto("igrejaUF")).filter(String::isNotEmpty).joinToString(", "))
    Campo("CNPJ", o.texto("cnpj"))
    Campo("Pastor", listOf(o.texto("pastor"), o.texto("pastorUF")).filter(String::isNotEmpty).joinToString(" · "))
    Campo("E-mail do pastor", o.texto("emailPastor"))
    Campo("Responsável", if (resp != null) resp.texto("nome") else o.texto("responsavel"))
    if (resp != null) Campo("E-mail do responsável", resp.texto("email"))
}

@Composable
private fun LinhaTabela(celulas: List<String>, cabecalho: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
    celulas.forEachIndexed { i, c ->
        Text(
            c, Modifier.weight(if (i == 0) 2.2f else 1f), textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
            style = if (cabecalho) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (celulas[0].equals("total", true)) FontWeight.Bold else null,
            color = if (cabecalho) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun Lideranca(vm: PortalViewModel, a: Acesso) = Rolagem {
    if (a.nivel == NivelIgreja.IGREJA) {
        Secao("Pastores e ungidos")
        Mostrar(carregar(vm, a) { vm.repo.pastores(a.id) }) { l -> if (l.isEmpty()) Aviso("Nenhum registro.") else l.forEach { Cartao { LinhaPessoa(it.nome, it.detalhe) } } }
    }
    Secao("Secretários")
    Mostrar(carregar(vm, a) { vm.repo.secretarios(a) }) { l -> if (l.isEmpty()) Aviso("Nenhum registro.") else l.forEach { Cartao { LinhaPessoa(it.nome, it.email) } } }
}

@Composable
private fun Buscar(vm: PortalViewModel, a: Acesso) {
    var texto by remember { mutableStateOf("") }
    var filtro by remember { mutableStateOf("") }
    val buscar = { if (texto.trim().length >= 3) filtro = texto.trim() }
    Column(Modifier.padding(16.dp)) {
        OutlinedTextField(
            texto, { texto = it }, Modifier.fillMaxWidth(), label = { Text("Nome, CPF ou e-mail") }, singleLine = true,
            supportingText = { Text("Digite pelo menos 3 letras.") }, trailingIcon = { TextButton(buscar, enabled = texto.trim().length >= 3) { Text("Buscar") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false), keyboardActions = KeyboardActions { buscar() },
        )
        if (filtro.isNotEmpty()) Mostrar(carregar(vm, a, filtro) { vm.repo.buscarMembros(a, filtro) }) { l ->
            LazyColumn { items(l) { Cartao { LinhaPessoa(it.nome, it.detalhe) } }; if (l.isEmpty()) item { Aviso("Ninguém encontrado.") } }
        }
    }
}

private sealed interface Operacao {
    data object Criar : Operacao
    data class Trocar(val g: Grupo) : Operacao
    data class Baixar(val g: Grupo) : Operacao
}

@Composable
private fun Grupos(vm: PortalViewModel, acoes: Acoes, a: Acesso) {
    val fonte = carregar(vm, a) { vm.repo.grupos(a.id) }
    val escopo = rememberCoroutineScope()
    var operacao by remember { mutableStateOf<Operacao?>(null) }
    var enviando by remember { mutableStateOf(false) }

    /** Toda alteração no portal passa por confirmação escrita e, havendo bloqueio de tela, por digital/PIN. */
    fun executar(titulo: String, bloco: suspend () -> String) {
        val enviar: () -> Unit = {
            if (!enviando) {
                enviando = true
                escopo.launch {
                    try {
                        vm.aviso = bloco().ifEmpty { "Pronto, alteração registrada no portal." }
                        operacao = null
                        fonte.recarregar()
                    } catch (e: ErroPortal) { vm.aviso = vm.tratar(e) } finally { enviando = false }
                }
            }
        }
        if (vm.cofre.aparelhoTemBloqueio()) acoes.autenticar(titulo, {}, enviar) else enviar()
    }

    when (val op = operacao) {
        Operacao.Criar -> FormularioGrupo(vm, a.id, "Novo grupo de assistência", true, enviando, { operacao = null }) { nome, r ->
            executar("Criar grupo") { vm.repo.criarGrupo(a.id, nome, r.id) }
        }
        is Operacao.Trocar -> FormularioGrupo(vm, a.id, "Novo responsável por ${op.g.nome}", false, enviando, { operacao = null }) { _, r ->
            executar("Trocar responsável") { vm.repo.trocarResponsavel(a.id, op.g.id, r.id) }
        }
        else -> ListaDeGrupos(vm, fonte) { operacao = it }
    }
    (operacao as? Operacao.Baixar)?.takeIf { vm.aviso == null }?.let { op ->
        AlertDialog(
            { operacao = null }, title = { Text("Desativar ${op.g.nome}?") },
            text = { Text("O grupo será desativado no portal da igreja, para todos. O app não consegue desfazer.") },
            confirmButton = { TextButton({ executar("Desativar ${op.g.nome}") { vm.repo.baixarGrupo(a.id, op.g.id) } }, enabled = !enviando) { Text("Desativar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ operacao = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ListaDeGrupos(vm: PortalViewModel, fonte: Fonte<List<Grupo>>, aoOperar: (Operacao) -> Unit) =
    Mostrar(fonte) { grupos ->
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item { Button({ aoOperar(Operacao.Criar) }, Modifier.fillMaxWidth().padding(bottom = 12.dp)) { Text("Novo grupo de assistência") } }
            if (grupos.isEmpty()) item { Aviso("Nenhum grupo cadastrado.") }
            items(grupos, key = { it.id + it.nome }) { g ->
                Cartao({ vm.abrir(Tela.VerNivel(Acesso(NivelIgreja.GRUPO, g.id, g.nome))) }) {
                    Text(g.nome, fontWeight = FontWeight.SemiBold)
                    Text("Responsável: ${g.responsavel.ifEmpty { "não informado" }}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), Arrangement.End) {
                        TextButton({ aoOperar(Operacao.Baixar(g)) }) { Text("Desativar") }
                        TextButton({ aoOperar(Operacao.Trocar(g)) }) { Text("Trocar responsável") }
                    }
                }
            }
        }
    }

@Composable
private fun FormularioGrupo(
    vm: PortalViewModel, igreja: String, titulo: String, pedeNome: Boolean, enviando: Boolean, aoFechar: () -> Unit, aoSalvar: (String, Pessoa) -> Unit,
) {
    var nome by remember { mutableStateOf("") }
    var busca by remember { mutableStateOf("") }
    var escolhido by remember { mutableStateOf<Pessoa?>(null) }
    val pessoas = carregar(vm, igreja) { vm.repo.possiveisResponsaveis(igreja, "") }
    BackHandler(onBack = aoFechar)
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp)) {
        Text(titulo, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge)
        if (pedeNome) OutlinedTextField(nome, { nome = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Nome do grupo") }, singleLine = true, supportingText = { Text("Pelo menos 4 letras.") })
        OutlinedTextField(busca, { busca = it }, Modifier.fillMaxWidth(), label = { Text("Procurar responsável") }, singleLine = true)
        Box(Modifier.weight(1f)) {
            Mostrar(pessoas) { l ->
                val visiveis = l.filter { it.nome.contains(busca.trim(), true) }
                LazyColumn {
                    items(visiveis) { p ->
                        Row(Modifier.fillMaxWidth().clickable { escolhido = p }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(escolhido == p, { escolhido = p }); Text(p.nome)
                        }
                    }
                    if (visiveis.isEmpty()) item { Aviso("Ninguém encontrado.") }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
            OutlinedButton(aoFechar, Modifier.weight(1f)) { Text("Cancelar") }
            Button(
                { escolhido?.let { aoSalvar(nome, it) } }, Modifier.weight(1f),
                enabled = !enviando && escolhido?.id?.isNotEmpty() == true && (!pedeNome || nome.trim().length >= 4),
            ) { Text("Salvar") }
        }
    }
}

@Composable
private fun Membros(vm: PortalViewModel, a: Acesso) {
    var busca by remember { mutableStateOf("") }
    Mostrar(carregar(vm, a) { vm.repo.membros(a.id) }) { todos ->
        val lista = todos.filter { it.nome.contains(busca.trim(), true) }
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item {
                OutlinedTextField(busca, { busca = it }, Modifier.fillMaxWidth().padding(bottom = 12.dp), label = { Text("Procurar") }, singleLine = true,
                    supportingText = { Text("${lista.size} de ${todos.size} pessoas") })
            }
            items(lista) { m ->
                Cartao(if (m.id.isEmpty()) null else ({ vm.abrir(Tela.VerMembro(a.id, m.id, m.nome)) })) {
                    LinhaPessoa(m.nome, listOf(m.categoria, m.situacao).filter(String::isNotEmpty).joinToString(" · "))
                }
            }
        }
    }
}

@Composable
fun TelaMembro(vm: PortalViewModel, acoes: Acoes, t: Tela.VerMembro) = Pagina(t.nome, vm::voltar) { espaco ->
    var revelar by remember { mutableStateOf(false) }
    Column(Modifier.padding(espaco).verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp)) {
        Mostrar(carregar(vm, t) { vm.repo.membro(t.grupo, t.membro) }) { o ->
            fun doc(v: String) = if (revelar) v else mascarar(v)
            Column {
                Secao("Contato")
                Cartao {
                    Contato("Celular", o.texto("celular"), "Ligar", acoes.ligar)
                    Contato("Telefone", o.texto("telefone"), "Ligar", acoes.ligar)
                    Contato("E-mail", o.texto("email"), "Escrever", acoes.email)
                    Campo("Endereço", listOf(o.texto("logradouro"), o.texto("complemento"), o.texto("bairro"), o.texto("cidade"), o.texto("estado"), o.texto("cep")).filter(String::isNotEmpty).joinToString(", "))
                }
                Secao("Dados pessoais")
                Cartao {
                    Campo("Categoria", o.texto("categoria", "nomeCategoria"))
                    Campo("Situação", o.texto("situacao", "nomeSituacao"))
                    Campo("Nascimento", data(o.texto("dataNascimento")).dia())
                    Campo("Na igreja desde", data(o.texto("membroDesde")).dia())
                    Campo("CPF", doc(o.texto("cpf")))
                    Campo("RG", doc(o.texto("rg")))
                    if (revelar) Campo("Tipo sanguíneo", o.texto("tipoSanguineo"))
                    TextButton({
                        if (revelar) revelar = false
                        else if (vm.cofre.aparelhoTemBloqueio()) acoes.autenticar("Mostrar documentos", {}) { revelar = true } else revelar = true
                    }) { Text(if (revelar) "Ocultar documentos" else "Mostrar documentos") }
                }
            }
        }
        Secao("Funções")
        Mostrar(carregar(vm, t) { vm.repo.funcoes(t.grupo, t.membro) }) { l ->
            if (l.isEmpty()) Aviso("Nenhuma função registrada.") else l.forEach {
                Cartao { Text(it.funcao, fontWeight = FontWeight.Medium); Text(listOf(it.igreja, listOf(it.inicio, it.fim).filter(String::isNotEmpty).joinToString(" a ")).filter(String::isNotEmpty).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Secao("Seminários")
        Mostrar(carregar(vm, t) { vm.repo.seminarios(t.grupo, t.membro) }) { l ->
            if (l.isEmpty()) Aviso("Nenhum seminário registrado.") else l.forEach {
                Cartao { Text(it.classe, fontWeight = FontWeight.Medium); Text(listOf(it.data, it.local).filter(String::isNotEmpty).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun Contato(rotulo: String, valor: String, acao: String, aoTocar: (String) -> Unit) {
    if (valor.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Campo(rotulo, valor) }
        TextButton({ aoTocar(valor) }) { Text(acao) }
    }
}
