package portalmaranata.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import portalmaranata.dados.Categoria
import portalmaranata.dados.Comunicado
import portalmaranata.dados.ErroPortal
import portalmaranata.dados.Modulo
import portalmaranata.dados.NivelIgreja
import portalmaranata.dados.RelatorioIntegracao
import portalmaranata.dados.ResultadoComunicados
import portalmaranata.dados.diaHora
import portalmaranata.seguranca.Nivel

@Composable
fun Raiz(vm: PortalViewModel, acoes: Acoes) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    if (vm.adulterado) { TelaAdulterado(); return@Surface }
    when (vm.fase) {
        Fase.ENTRAR -> TelaEntrar(vm, acoes)
        Fase.BLOQUEADO -> TelaBloqueada(vm, acoes)
        Fase.ABERTO -> {
            BackHandler(vm.pilha.size > 1) { vm.voltar() }
            // Telas de baixo continuam vivas (listas, rolagem, navegador), mas mudas para leitores de tela.
            vm.pilha.forEachIndexed { i, t ->
                key(i, t) {
                    val coberta = if (i < vm.pilha.lastIndex) Modifier.clearAndSetSemantics {} else Modifier
                    Surface(Modifier.fillMaxSize().then(coberta), color = MaterialTheme.colorScheme.background) { Conteudo(vm, acoes, t) }
                }
            }
            vm.aviso?.let { texto ->
                AlertDialog({ vm.aviso = null }, { TextButton({ vm.aviso = null }) { Text("Entendi") } }, text = { Text(texto) })
            }
        }
    }
}

@Composable
private fun Conteudo(vm: PortalViewModel, acoes: Acoes, t: Tela) = when (t) {
    Tela.Inicio -> TelaInicio(vm, acoes)
    is Tela.LerComunicado -> TelaComunicado(vm, acoes, t.c)
    is Tela.VerNivel -> TelaNivel(vm, acoes, t.a)
    is Tela.VerMembro -> TelaMembro(vm, acoes, t)
    is Tela.Navegador -> TelaNavegador(vm, acoes, t)
    is Tela.VerDocumento -> TelaDocumento(vm, acoes, t.d)
    Tela.Seguranca -> TelaSeguranca(vm)
    Tela.Relatorio -> TelaRelatorio(vm, acoes)
}

@Composable
private fun TelaInicio(vm: PortalViewModel, acoes: Acoes) {
    // As listas ficam aqui em cima para trocar de aba sem baixar tudo de novo.
    val modulos = carregar(vm) { vm.repo.modulos() }
    val comunicados = carregar(vm) { vm.repo.comunicados() }
    val acessos = carregar(vm) { vm.repo.acessos() }
    Scaffold(
        topBar = {
            FaixaIgreja("Paz do Senhor, ${vm.cliente.sessao?.nome.orEmpty()}") {
                IconButton({ comunicados.recarregar(); modulos.recarregar(); acessos.recarregar() }) { Icon(Icons.Default.Refresh, "Atualizar", tint = Color.White) }
                IconButton({ vm.bloquear() }) { Icon(Icons.Default.Lock, "Bloquear", tint = Color.White) }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                listOf("Comunicados" to Icons.Default.MailOutline, "Igreja" to Icons.Default.Home, "Módulos" to Icons.AutoMirrored.Filled.List)
                    .forEachIndexed { i, (nome, icone) ->
                        NavigationBarItem(vm.aba == i, { vm.aba = i }, { Icon(icone, null) }, label = { Text(nome) })
                    }
            }
        },
    ) { espaco ->
        Box(Modifier.padding(espaco).fillMaxSize()) {
            when (vm.aba) {
                0 -> AbaComunicados(vm, acoes, comunicados, modulos)
                1 -> AbaIgreja(vm, acessos)
                else -> AbaModulos(vm, modulos)
            }
        }
    }
}

@Composable
private fun AbaComunicados(vm: PortalViewModel, acoes: Acoes, fonte: Fonte<ResultadoComunicados>, modulos: Fonte<List<Modulo>>) {
    // O painel do módulo Secretários abre primeiro: é onde a igreja publica os comunicados às secretarias.
    val secretarios = (modulos.estado as? Carga.Pronto)?.valor.orEmpty().firstOrNull { it.eSecretarios && !it.pendente }
    var noPainel by rememberSaveable { mutableStateOf(true) }
    var filtro by remember { mutableStateOf<Categoria?>(null) }
    val abrirModulo = abridorDeModulo(vm)
    val doPortal = (modulos.estado as? Carga.Pronto)?.valor.orEmpty().filter { it.pareceComunicado && !it.pendente && it != secretarios }
    Column {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            val painel = secretarios != null && noPainel
            if (secretarios != null) FilterChip(painel, { noPainel = true }, { Text(secretarios.nome) })
            FilterChip(!painel && filtro == null, { noPainel = false; filtro = null }, { Text("Todos") })
            Categoria.entries.forEach { c -> FilterChip(!painel && filtro == c, { noPainel = false; filtro = c }, { Text(c.rotulo) }) }
        }
        if (secretarios != null && noPainel) {
            val endereco = carregar(vm) { vm.repo.enderecoDoModulo(secretarios) }
            Mostrar(endereco) { url -> key(url) { PainelWeb(vm, acoes, secretarios.nome, url, vm.pilha.size == 1, Modifier.weight(1f)) } }
            return@Column
        }
        Mostrar(fonte) { r ->
            val lista = r.itens.filter { filtro == null || it.categoria == filtro }
            LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp)) {
                items(doPortal, key = { "m${it.id}" }) { m ->
                    Cartao({ abrirModulo(m) }) {
                        Text(m.nome, fontWeight = FontWeight.SemiBold)
                        Text("Abrir no portal", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                items(lista, key = { it.id + it.titulo }) { c -> CartaoComunicado(c, c.id !in vm.lidos) { vm.marcarLido(c.id); vm.abrir(Tela.LerComunicado(c)) } }
                if (lista.isEmpty()) item {
                    Aviso(
                        if (r.itens.isEmpty() && r.semAcesso.isNotEmpty()) "Sua conta não recebe comunicados de: ${r.semAcesso.joinToString()}. Veja a aba Módulos para os demais."
                        else "Nada por aqui no momento.",
                    )
                }
                if (r.falhas.isNotEmpty()) item { Aviso(r.falhas.joinToString("\n"), "Tentar de novo", fonte.recarregar) }
            }
        }
    }
}

@Composable
private fun CartaoComunicado(c: Comunicado, novo: Boolean, aoTocar: () -> Unit) = Cartao(aoTocar) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (novo) Box(Modifier.padding(end = 8.dp).size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).semantics { contentDescription = "Não lido" })
        Text(c.origem, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
    Text(c.titulo, Modifier.padding(top = 4.dp), fontWeight = if (novo) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.titleMedium)
    val previa = textoDeHtml(c.html).text.trim().replace(Regex("\\s+"), " ")
    if (previa.isNotEmpty()) Text(previa, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (c.data != null) Text(c.data.diaHora(), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TelaComunicado(vm: PortalViewModel, acoes: Acoes, c: Comunicado) {
    var link by remember { mutableStateOf<String?>(null) }
    val texto = textoDeHtml(c.html) { link = it }
    Pagina(c.categoria.rotulo, vm::voltar, {
        IconButton({
            acoes.compartilharTexto(c.titulo, listOf(c.titulo, c.data.diaHora(), texto.text.trim(), c.origem).filter(String::isNotEmpty).joinToString("\n\n"))
        }) { Icon(Icons.Default.Share, "Compartilhar") }
    }) { espaco ->
        Column(Modifier.padding(espaco).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text(c.origem, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Text(c.titulo, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.headlineSmall)
            if (c.data != null) Text((if (c.categoria == Categoria.REUNIAO) "Reunião em " else "Publicado em ") + c.data.diaHora(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            Text(texto, style = MaterialTheme.typography.bodyLarge)
        }
    }
    link?.let { ConfirmarSaida(it, { link = null }, acoes.abrirSite) }
}

@Composable
private fun AbaIgreja(vm: PortalViewModel, fonte: Fonte<List<portalmaranata.dados.Acesso>>) = Mostrar(fonte) { acessos ->
    LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp)) {
        if (acessos.isEmpty()) item { Aviso("Sua conta não tem igrejas ou grupos para administrar.") }
        NivelIgreja.entries.forEach { nivel ->
            val deste = acessos.filter { it.nivel == nivel }
            if (deste.isNotEmpty()) {
                item { Secao(nivel.rotulo) }
                items(deste, key = { "${it.nivel}-${it.id}" }) { a -> Cartao({ vm.abrir(Tela.VerNivel(a)) }) { LinhaPessoa(a.nome, "") } }
            }
        }
    }
}

@Composable
private fun abridorDeModulo(vm: PortalViewModel): (Modulo) -> Unit {
    val escopo = rememberCoroutineScope()
    return { m ->
        if (m.id == Modulo.SGI) vm.aba = 1
        else escopo.launch { try { vm.abrir(Tela.Navegador(m.nome, vm.repo.enderecoDoModulo(m))) } catch (e: ErroPortal) { vm.aviso = vm.tratar(e) } }
    }
}

@Composable
private fun AbaModulos(vm: PortalViewModel, fonte: Fonte<List<Modulo>>) {
    val abrir = abridorDeModulo(vm)
    LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp)) {
        item { Secao("Módulos do portal") }
        when (val e = fonte.estado) {
            is Carga.Pronto -> {
                if (e.valor.isEmpty()) item { Aviso("Nenhum módulo liberado para sua conta.") }
                items(e.valor) { m ->
                    Cartao(if (m.pendente) null else ({ abrir(m) })) {
                        Text(m.nome, fontWeight = FontWeight.SemiBold)
                        val detalhe = if (m.pendente) "Acesso aguardando liberação" else m.descricao
                        if (detalhe.isNotEmpty() && detalhe != m.nome) Text(detalhe, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            else -> item { Mostrar(fonte) {} }
        }
        item { Secao("Aplicativo") }
        item { Cartao({ vm.abrir(Tela.Seguranca) }) { Text("Segurança deste aparelho", fontWeight = FontWeight.SemiBold) } }
        item { Cartao({ vm.abrir(Tela.Relatorio) }) { Text("Relatório de integração", fontWeight = FontWeight.SemiBold) } }
        item {
            OutlinedButton({ vm.sair() }, Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, null, Modifier.padding(end = 8.dp)); Text("Sair e apagar tudo do aparelho")
            }
        }
    }
}

@Composable
private fun TelaSeguranca(vm: PortalViewModel) {
    val itens = remember { vm.aparelho.relatorio(vm.cofre.aparelhoTemBloqueio()) }
    Pagina("Segurança deste aparelho", vm::voltar) { espaco -> ListaSeguranca(itens, Modifier.padding(espaco)) }
}

@Composable
fun ListaSeguranca(itens: List<portalmaranata.seguranca.Item>, modifier: Modifier = Modifier) =
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp)) {
        items(itens) { i ->
            Cartao {
                val (rotulo, cor) = when (i.nivel) {
                    Nivel.OK -> "Tudo certo" to Color(0xFF2E7D46)
                    Nivel.ATENCAO -> "Atenção" to Color(0xFFB26A00)
                    Nivel.RISCO -> "Risco" to MaterialTheme.colorScheme.error
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(i.titulo, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Surface(color = cor, shape = CircleShape) {
                        Text(rotulo, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), color = if (i.nivel == Nivel.RISCO) MaterialTheme.colorScheme.onError else Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Text(i.detalhe, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { Aviso("O app protege os dados dele. Para procurar vírus em outros aplicativos, use o Play Protect, na Play Store.") }
    }

@Composable
private fun TelaRelatorio(vm: PortalViewModel, acoes: Acoes) {
    val fonte = carregar(vm) { RelatorioIntegracao.gerar(vm.repo) }
    Pagina("Relatório de integração", vm::voltar, {
        (fonte.estado as? Carga.Pronto)?.let { r -> IconButton({ acoes.compartilharTexto("Relatório de integração", r.valor) }) { Icon(Icons.Default.Share, "Compartilhar") } }
    }) { espaco ->
        Column(Modifier.padding(espaco).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Mostra só o formato das respostas do portal, sem nomes, documentos ou senha. Confira antes de compartilhar.")
            Spacer(Modifier.height(12.dp))
            Mostrar(fonte) { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
