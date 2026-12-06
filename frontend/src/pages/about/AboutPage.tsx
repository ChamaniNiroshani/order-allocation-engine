import { useState } from 'react'
import { Card } from '../../components/Card'
import { BookIcon, BranchIcon, ChartIcon, CodeIcon, ExternalIcon, VideoIcon } from '../../components/icons'
import { AUTHOR_URL, FACTS, FACTS_NOTE, LINKS, STACK } from './content'
import type { AboutLink } from './content'
import styles from './AboutPage.module.css'

const ICONS = { code: CodeIcon, chart: ChartIcon, branch: BranchIcon, book: BookIcon, video: VideoIcon }

function LinkCard({ link }: { link: AboutLink }) {
  const Icon = ICONS[link.icon]
  const body = (
    <>
      <span className={styles.linkIcon}>
        <Icon size={20} />
      </span>
      <span className={styles.linkText}>
        <strong>{link.title}</strong>
        <span>{link.detail}</span>
      </span>
      {link.href && <ExternalIcon size={16} />}
    </>
  )
  return link.href ? (
    <a className={styles.link} href={link.href} target="_blank" rel="noreferrer">
      {body}
    </a>
  ) : (
    <div className={`${styles.link} ${styles.unavailable}`} aria-disabled="true">
      {body}
    </div>
  )
}

/** Shows /architecture.png when that file exists in public/, and a placeholder until then. */
function ArchitectureFigure() {
  const [missing, setMissing] = useState(false)
  return (
    <figure className={styles.figure}>
      {missing ? (
        <div className={styles.placeholder}>
          <strong>Architecture diagram</strong>
          <span>Put the image at frontend/public/architecture.png and it appears here.</span>
        </div>
      ) : (
        <img src="/architecture.png" alt="Architecture diagram of the Order Allocation Engine" onError={() => setMissing(true)} />
      )}
      <figcaption>
        Orders, checkout and fulfilment run in one Spring Boot app on one PostgreSQL database. Prometheus, Grafana and Jaeger
        watch it.
      </figcaption>
    </figure>
  )
}

export function AboutPage() {
  return (
    <div className={styles.page}>
      <Card label="Order Allocation Engine" className={styles.hero}>
        <h1>Order Allocation Engine</h1>
        <p>
          A Spring Boot backend that allocates stock under concurrent load without overselling, undoes failed payments with a
          saga, and was chaos-tested by killing its own database.
        </p>
      </Card>

      <section aria-label="Key facts">
        <div className={styles.facts}>
          {FACTS.map((fact) => (
            <Card key={fact.key} label={fact.key} className={styles.fact}>
              <p className={`${styles.value} ${styles[fact.tone]} mono`}>
                {fact.value}
                {fact.unit && <span className={styles.unit}> {fact.unit}</span>}
              </p>
              <p className={styles.detail}>{fact.detail}</p>
            </Card>
          ))}
        </div>
        <p className={styles.note}>{FACTS_NOTE}</p>
      </section>

      <Card label="Architecture" className={styles.section}>
        <h2>Architecture</h2>
        <ArchitectureFigure />
      </Card>

      <Card label="Built with" className={styles.section}>
        <h2>Built with</h2>
        <ul className={styles.chips}>
          {STACK.map((name) => (
            <li key={name}>{name}</li>
          ))}
        </ul>
      </Card>

      <section aria-label="Links" className={styles.links}>
        {LINKS.map((link) => (
          <LinkCard key={link.title} link={link} />
        ))}
      </section>

      <footer className={styles.footer}>
        <span>Built by Chamani — UCSC Computer Science</span>
        <a href={AUTHOR_URL} target="_blank" rel="noreferrer">
          GitHub <ExternalIcon size={16} />
        </a>
      </footer>
    </div>
  )
}
